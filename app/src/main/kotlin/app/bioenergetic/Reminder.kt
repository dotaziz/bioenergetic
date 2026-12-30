package app.bioenergetic

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import app.bioenergetic.data.SettingsStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** One quiet notification a day, left out on days the person has already practised. */
class Reminder : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = SettingsStore(app).load()
                // Alarms are lost when the phone restarts, so every wake-up sets the next one.
                plan(app, settings.reminder)
                if (intent.action == RING && settings.reminder != null && LocalDate.now() !in settings.practice) show(app)
            } catch (error: SecurityException) {
                Log.w("Reminder", "Not allowed to remind", error)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val RING = "app.bioenergetic.RING"
        private const val CHANNEL = "reminder"

        fun allowed(context: Context) =
            Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        /** Sets the next reminder, or cancels it when [time] is null. */
        fun plan(context: Context, time: LocalTime?) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val ring = PendingIntent.getBroadcast(
                context, 0, Intent(context, Reminder::class.java).setAction(RING), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            if (time == null) return alarms.cancel(ring)
            val at = next(LocalDateTime.now(), time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring)
        }

        fun next(now: LocalDateTime, time: LocalTime): LocalDateTime =
            now.toLocalDate().atTime(time).let { if (it > now) it else it.plusDays(1) }

        private fun show(context: Context) {
            if (!allowed(context)) return
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            manager.notify(
                1,
                NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_reminder)
                    .setContentTitle("A few quiet minutes?").setContentText("Feel your feet, and let your breath drop. Only if today suits you.")
                    .setContentIntent(open).setAutoCancel(true).build(),
            )
        }
    }
}
