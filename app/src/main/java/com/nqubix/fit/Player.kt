package com.nqubix.fit

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

enum class Kind { WARM, WORK, REST, COOL }
data class Step(val kind: Kind, val title: String, val seconds: Int, val reps: Int = 0)
data class Play(val steps: List<Step>, val index: Int, val leftMs: Long, val totalMs: Long,
                val paused: Boolean = false, val done: Boolean = false) {
    val step get() = steps[index]
}

object Player {
    val state = MutableStateFlow<Play?>(null)
    var cue: (String) -> Unit = {}
    private var job: Job? = null

    fun start(c: Context, list: List<Exercise>, cool: Boolean) {
        val t = c.localized()
        val steps = mutableListOf(Step(Kind.WARM, t.getString(R.string.warm), 30))
        list.forEachIndexed { i, e ->
            repeat(e.sets) { s ->
                steps += Step(Kind.WORK, e.name, if (e.isReps) 0 else e.amount, if (e.isReps) e.amount else 0)
                val last = i == list.lastIndex && s == e.sets - 1
                if (!last && e.rest > 0) steps += Step(Kind.REST, t.getString(R.string.rest), e.rest)
            }
        }
        if (cool) steps += Step(Kind.COOL, t.getString(R.string.cool), 30)
        state.value = Play(steps, 0, 30000, 30000)
        c.startForegroundService(Intent(c, WorkoutService::class.java))
    }

    fun run() {
        job?.cancel()
        job = CoroutineScope(Dispatchers.Main).launch {
            var last = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(100)
                val now = SystemClock.elapsedRealtime()
                val p = state.value ?: break
                if (!p.paused && !p.done && p.step.seconds > 0) {
                    val left = p.leftMs - (now - last)
                    if (left <= 0) next() else {
                        if (left <= 3000 && (left + 999) / 1000 != (p.leftMs + 999) / 1000) cue("")
                        state.value = p.copy(leftMs = left)
                    }
                }
                last = now
            }
        }
    }

    private fun go(i: Int) {
        val p = state.value ?: return
        val s = p.steps[i]
        state.value = p.copy(index = i, leftMs = s.seconds * 1000L, totalMs = s.seconds * 1000L, paused = false)
        cue(s.title)
    }
    fun next() {
        val p = state.value ?: return
        if (p.index < p.steps.lastIndex) go(p.index + 1) else state.value = p.copy(done = true)
    }
    fun redo() { state.value?.let { go(it.index) } }
    fun toggle() { state.value?.let { state.value = it.copy(paused = !it.paused) } }
    fun plus() { state.value?.let { state.value = it.copy(leftMs = it.leftMs + 10000, totalMs = it.totalMs + 10000) } }
    fun stop(c: Context) { job?.cancel(); state.value = null; c.stopService(Intent(c, WorkoutService::class.java)) }
}

class WorkoutService : Service() {
    private var tts: TextToSpeech? = null
    private var tone: ToneGenerator? = null
    private var lock: PowerManager.WakeLock? = null
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val t = localized()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("run", t.getString(R.string.workout), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "run").setSmallIcon(R.drawable.icon)
            .setContentTitle(t.getString(R.string.workout)).setContentIntent(open).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        if (tone == null) {
            tone = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            lock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fit:run").apply { acquire(3 * 60 * 60 * 1000L) }
            tts = TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = t.resources.configuration.locales[0]
                    Player.state.value?.let { say(it.step.title) }
                }
            }
        }
        Player.cue = { text ->
            tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            if (text.isNotEmpty()) {
                @Suppress("DEPRECATION")
                (getSystemService(VIBRATOR_SERVICE) as Vibrator)
                    .vibrate(VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE))
                say(text)
            }
        }
        Player.run()
        return START_NOT_STICKY
    }
    private fun say(s: String) { tts?.speak(s, TextToSpeech.QUEUE_FLUSH, null, "cue") }
    override fun onDestroy() {
        Player.cue = {}
        tts?.shutdown(); tone?.release()
        lock?.let { if (it.isHeld) it.release() }
    }
}
