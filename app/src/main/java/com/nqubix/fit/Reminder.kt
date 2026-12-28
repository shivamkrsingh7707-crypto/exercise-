package com.nqubix.fit

import android.app.*
import android.content.*
import android.os.Build
import java.time.ZonedDateTime

fun schedule(c: Context) {
    val alarms = c.getSystemService(AlarmManager::class.java)
    val pi = PendingIntent.getBroadcast(c, 7, Intent(c, ReminderReceiver::class.java).setAction("remind"),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    alarms.cancel(pi)
    val p = c.prefs()
    if (p[Keys.on] != true) return
    val days = p[Keys.days].orEmpty()
    val minutes = p[Keys.time] ?: 420
    val now = ZonedDateTime.now()
    val at = (0L..7L).map { now.toLocalDate().plusDays(it).atTime(minutes / 60, minutes % 60).atZone(now.zone) }
        .firstOrNull { it.isAfter(now) && it.dayOfWeek.value.toString() in days } ?: return
    val ms = at.toInstant().toEpochMilli()
    if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms())
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
    else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == "remind") {
            val t = c.localized()
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("remind", t.getString(R.string.reminder), NotificationManager.IMPORTANCE_HIGH))
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            nm.notify(2, Notification.Builder(c, "remind").setSmallIcon(R.drawable.icon)
                .setContentTitle(t.getString(R.string.remind_text)).setContentIntent(open).setAutoCancel(true).build())
        }
        schedule(c)
    }
}
