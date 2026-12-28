@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
package com.nqubix.fit

import android.Manifest
import android.app.Application
import android.app.TimePickerDialog
import android.content.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.format.TextStyle

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = Db.get(app).dao()
    val list = dao.all()
    fun save(vararg e: Exercise) = viewModelScope.launch { dao.save(e.toList()) }
    fun delete(e: Exercise) = viewModelScope.launch { dao.delete(e) }
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.localized())
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        schedule(this)
        setContent {
            MaterialTheme(darkColorScheme(primary = Color(0xFF35F2C2), background = Color(0xFF0B0F1A),
                surface = Color(0xFF151B2B), onPrimary = Color(0xFF00261C))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val play by Player.state.collectAsState()
                    var tab by rememberSaveable { mutableIntStateOf(0) }
                    play?.let { PlayerScreen(it) } ?: Scaffold(bottomBar = {
                        NavigationBar {
                            listOf(R.string.workout to "●", R.string.settings to "⚙").forEachIndexed { i, x ->
                                NavigationBarItem(tab == i, { tab = i }, { Text(x.second) }, label = { Text(str(x.first)) })
                            }
                        }
                    }) { pad -> Box(Modifier.padding(pad).padding(16.dp)) { if (tab == 0) Home(vm) else SettingsScreen() } }
                }
            }
        }
    }
}

@Composable
fun Home(vm: MainViewModel) {
    val list by vm.list.collectAsState(emptyList())
    var editing by remember { mutableStateOf<Exercise?>(null) }
    val c = LocalContext.current
    fun move(i: Int, j: Int) {
        val m = list.toMutableList()
        m[i] = list[j]; m[j] = list[i]
        vm.save(*m.mapIndexed { n, e -> e.copy(pos = n) }.toTypedArray())
    }
    Column {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) item { Text(str(R.string.empty)) }
            itemsIndexed(list, key = { _, e -> e.id }) { i, e ->
                Card(onClick = { editing = e }, modifier = Modifier.fillMaxWidth().animateItem()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = MaterialTheme.typography.titleMedium)
                            Text("${e.sets} × ${e.amount} ${str(if (e.isReps) R.string.reps else R.string.seconds)}")
                        }
                        TextButton({ move(i, i - 1) }, enabled = i > 0) { Text("▲") }
                        TextButton({ move(i, i + 1) }, enabled = i < list.lastIndex) { Text("▼") }
                    }
                }
            }
        }
        OutlinedButton({ editing = Exercise(name = "", isReps = false, amount = 30, sets = 3, rest = 20,
            pos = (list.maxOfOrNull { it.pos } ?: -1) + 1) }, Modifier.fillMaxWidth()) { Text(str(R.string.add)) }
        Button({ Player.start(c, list, c.prefs()[Keys.cool] ?: false) }, Modifier.fillMaxWidth(),
            enabled = list.isNotEmpty()) { Text(str(R.string.start)) }
    }
    editing?.let { e -> Editor(e, { editing = null }, { vm.save(it); editing = null }, { vm.delete(e); editing = null }) }
}

@Composable
fun Editor(e: Exercise, close: () -> Unit, save: (Exercise) -> Unit, delete: () -> Unit) {
    var name by remember { mutableStateOf(e.name) }
    var reps by remember { mutableStateOf(e.isReps) }
    var amount by remember { mutableStateOf(e.amount.toString()) }
    var sets by remember { mutableStateOf(e.sets.toString()) }
    var rest by remember { mutableStateOf(e.rest.toString()) }
    val a = amount.toIntOrNull(); val s = sets.toIntOrNull(); val r = rest.toIntOrNull()
    val ok = name.isNotBlank() && a != null && a in 1..3600 && s != null && s in 1..20 && r != null && r in 0..600
    AlertDialog(onDismissRequest = close,
        confirmButton = { TextButton({ save(e.copy(name = name.trim(), isReps = reps, amount = a!!, sets = s!!, rest = r!!)) }, enabled = ok) { Text(str(R.string.save)) } },
        dismissButton = {
            Row {
                if (e.id != 0L) TextButton(delete) { Text(str(R.string.delete)) }
                TextButton(close) { Text(str(R.string.cancel)) }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text(str(R.string.name)) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!reps, { reps = false }, { Text(str(R.string.seconds)) })
                    FilterChip(reps, { reps = true }, { Text(str(R.string.reps)) })
                }
                OutlinedTextField(amount, { amount = it }, label = { Text(str(if (reps) R.string.reps else R.string.seconds)) })
                OutlinedTextField(sets, { sets = it }, label = { Text(str(R.string.sets)) })
                OutlinedTextField(rest, { rest = it }, label = { Text(str(R.string.rest_s)) })
            }
        })
}

@Composable
fun PlayerScreen(p: Play) {
    val c = LocalContext.current
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    BackHandler { Player.stop(c) }
    val color = MaterialTheme.colorScheme.primary
    val sweep by animateFloatAsState(if (p.totalMs > 0) p.leftMs * 360f / p.totalMs else 360f, label = "ring")
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (p.done) {
            Text(str(R.string.finished), style = MaterialTheme.typography.headlineMedium)
            Button({ Player.stop(c) }) { Text(str(R.string.done)) }
        } else {
            Text("${p.index + 1} / ${p.steps.size}")
            Text(p.step.title, style = MaterialTheme.typography.headlineMedium)
            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                    drawArc(color, -90f, sweep, false, style = Stroke(14.dp.toPx(), cap = StrokeCap.Round))
                }
                Text(if (p.step.seconds == 0) "× ${p.step.reps}" else "${(p.leftMs + 999) / 1000}", fontSize = 64.sp)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                if (p.step.seconds == 0) Button({ Player.next() }) { Text(str(R.string.done)) }
                else Button({ Player.toggle() }) { Text(str(if (p.paused) R.string.resume else R.string.pause)) }
                OutlinedButton({ Player.redo() }) { Text(str(R.string.redo)) }
                OutlinedButton({ Player.next() }) { Text(str(R.string.skip)) }
                if (p.step.kind == Kind.REST) OutlinedButton({ Player.plus() }) { Text(str(R.string.plus)) }
                TextButton({ Player.stop(c) }) { Text(str(R.string.stop)) }
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val p by c.store.data.collectAsState(c.prefs())
    fun set(after: () -> Unit = { schedule(c) }, change: (MutablePreferences) -> Unit) {
        scope.launch { c.store.edit { change(it) }; after() }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val time = p[Keys.time] ?: 420
    val days = p[Keys.days].orEmpty()
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("en" to "English", "hi" to "हिन्दी").forEach { (code, label) ->
                FilterChip((p[Keys.lang] ?: "en") == code,
                    { set({ (c as ComponentActivity).recreate() }) { it[Keys.lang] = code } }, { Text(label) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(str(R.string.cool_opt), Modifier.weight(1f))
            Switch(p[Keys.cool] ?: false, { v -> set { it[Keys.cool] = v } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(str(R.string.reminder), Modifier.weight(1f))
            Switch(p[Keys.on] ?: false, { v ->
                if (v && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                set {
                    it[Keys.on] = v
                    if (v && days.isEmpty()) it[Keys.days] = (1..7).map { d -> d.toString() }.toSet()
                }
            })
        }
        OutlinedButton({
            TimePickerDialog(c, { _, h, m -> set { it[Keys.time] = h * 60 + m } }, time / 60, time % 60, true).show()
        }) { Text("%02d:%02d".format(time / 60, time % 60)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DayOfWeek.entries.forEach { d ->
                val v = d.value.toString()
                FilterChip(v in days, { set { it[Keys.days] = if (v in days) days - v else days + v } },
                    { Text(d.getDisplayName(TextStyle.SHORT, c.resources.configuration.locales[0])) })
            }
        }
        OutlinedButton({
            c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
        }) { Text(str(R.string.allow_n)) }
        if (Build.VERSION.SDK_INT >= 31) OutlinedButton({
            c.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${c.packageName}")))
        }) { Text(str(R.string.allow_a)) }
    }
}
