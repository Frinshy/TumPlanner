package app.uniplaner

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
import app.uniplaner.data.Notifier
import app.uniplaner.shared.model.Reminder

/**
 * Reminders go to AlarmManager, so they fire with the app closed. Inexact alarms (no exact-alarm permission):
 * Android may move them by a few minutes. After a reboot they come back the next time the app starts.
 */
class AndroidNotifier(
    private val context: Context,
) : Notifier {
    /** Set by the activity: asks for POST_NOTIFICATIONS (Android 13+). */
    var askPermission: () -> Unit = {}

    override val available: Boolean
        get() =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    override fun show(
        title: String,
        text: String,
    ) = post(context, title, text)

    override fun schedule(reminders: List<Reminder>) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = prefs.getStringSet(KEYS, emptySet()).orEmpty()
        val now = System.currentTimeMillis()
        val next = reminders.filter { it.at > now }
        (old - next.map { it.key }.toSet()).forEach { alarms.cancel(pending(context, it, null)) }
        next.forEach { r -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pending(context, r.key, r)) }
        prefs.edit().putStringSet(KEYS, next.map { it.key }.toSet()).apply()
    }

    override fun requestPermission() = askPermission()

    companion object {
        private const val CHANNEL = "reminders"
        private const val PREFS = "notifier"
        private const val KEYS = "scheduled"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"

        private fun pending(
            context: Context,
            key: String,
            r: Reminder?,
        ): PendingIntent {
            val intent =
                Intent(context, ReminderReceiver::class.java).apply {
                    action = "app.uniplaner.REMINDER:$key"
                    r?.let {
                        putExtra(EXTRA_TITLE, it.title)
                        putExtra(EXTRA_TEXT, it.text)
                    }
                }
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun post(
            context: Context,
            title: String,
            text: String,
        ) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders and news", NotificationManager.IMPORTANCE_DEFAULT))
            val open =
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            val n =
                Notification
                    .Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(text))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
            // Throws SecurityException without POST_NOTIFICATIONS on Android 13+.
            runCatching { nm.notify((title + text).hashCode(), n) }
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val title = intent.getStringExtra(AndroidNotifier.EXTRA_TITLE) ?: return
        AndroidNotifier.post(context, title, intent.getStringExtra(AndroidNotifier.EXTRA_TEXT).orEmpty())
    }
}
