package pl.necek.wywoz

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object Reminder {
    private const val CHANNEL = "reminders"

    fun schedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        manager.cancel(pending)
        val store = Store(context)
        if (!store.reminderEnabled) return
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(store.reminderMinutes / 60, store.reminderMinutes % 60)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    fun next(context: Context): Pair<LocalDateTime, Pickup>? {
        val store = Store(context)
        if (!store.reminderEnabled) return null
        val now = LocalDateTime.now()
        val m = store.reminderMinutes
        return store.loadSchedule()?.pickups
            ?.map { it.date.minusDays(1).atTime(m / 60, m % 60) to it }
            ?.filter { it.first.isAfter(now) }
            ?.minByOrNull { it.first }
    }

    fun notifyTomorrow(context: Context) {
        val tomorrow = LocalDate.now().plusDays(1)
        val pickup = Store(context).loadSchedule()?.pickups?.firstOrNull { it.date == tomorrow } ?: return
        val types = pickup.types.joinToString(", ")
        post(context, "Jutro odbiór śmieci", types, "$types\nWystaw pojemniki dziś wieczorem.")
    }

    fun sendTest(context: Context): Boolean {
        val pickup = Store(context).loadSchedule()?.pickups?.firstOrNull { !it.date.isBefore(LocalDate.now()) } ?: return false
        val types = pickup.types.joinToString(", ")
        return post(context, "Test przypomnienia", types, "$types\nOdbiór: ${Dates.full(pickup.date)}.")
    }

    private fun post(context: Context, title: String, text: String, long: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!manager.areNotificationsEnabled()) return false
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Przypomnienia o odbiorze", NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        manager.notify(
            2,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(long))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
        return true
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminder.notifyTomorrow(context)
        Reminder.schedule(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Reminder.schedule(context)
        }
    }
}
