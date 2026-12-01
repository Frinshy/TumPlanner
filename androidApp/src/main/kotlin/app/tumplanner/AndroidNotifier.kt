package app.tumplanner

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
import android.provider.Settings
import app.tumplanner.data.Links
import app.tumplanner.data.Notice
import app.tumplanner.data.NoticeKind
import app.tumplanner.data.Notifier
import app.tumplanner.data.NotifyAccess
import app.tumplanner.shared.model.Reminder
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reminders go to AlarmManager, so they fire with the app closed. Inexact alarms (no exact-alarm permission):
 * Android may move them by a few minutes. The planned reminders are also kept in preferences, so
 * [BootReceiver] can set them again after a reboot.
 */
class AndroidNotifier(
    private val context: Context,
) : Notifier {
    /** Set by the activity: asks for POST_NOTIFICATIONS (Android 13+). */
    var askPermission: () -> Unit = {}

    private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override val access: NotifyAccess
        get() {
            val granted =
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            return when {
                granted && context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() -> NotifyAccess.ALLOWED
                granted -> NotifyAccess.BLOCKED
                // Android shows its question at most twice; after that only the settings help.
                prefs.getInt(ASKED, 0) >= 2 -> NotifyAccess.BLOCKED
                else -> NotifyAccess.ASK
            }
        }

    override fun show(notice: Notice) = post(context, notice)

    override val firesWhileClosed = true

    override fun schedule(reminders: List<Reminder>) {
        val now = System.currentTimeMillis()
        val next = reminders.filter { it.at > now }
        val old = prefs.getStringSet(KEYS, emptySet()).orEmpty()
        val alarms = context.getSystemService(AlarmManager::class.java)
        (old - next.map { it.key }.toSet()).forEach { alarms.cancel(pending(context, it, null)) }
        arm(context, next)
        prefs
            .edit()
            .putStringSet(KEYS, next.map { it.key }.toSet())
            .putString(PLANNED, encode(next))
            .apply()
    }

    override fun dismiss(tag: String) {
        context.getSystemService(NotificationManager::class.java).cancel(tag, ID)
    }

    override fun requestPermission() {
        prefs.edit().putInt(ASKED, prefs.getInt(ASKED, 0) + 1).apply()
        askPermission()
    }

    override val canOpenSettings = true

    override fun openSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    companion object {
        private const val PREFS = "notifier"
        private const val KEYS = "scheduled"
        private const val PLANNED = "planned"
        private const val ASKED = "asked"

        /** Every notification has this id; the tag tells them apart. */
        private const val ID = 1
        const val EXTRA_LINK = "link"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_TAG = "tag"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"

        /** The channel of each kind: its id, the name in the system settings, and how loud it is. */
        private fun channel(kind: NoticeKind) =
            when (kind) {
                NoticeKind.DEADLINE -> NotificationChannel("deadlines", "Deadline reminders", NotificationManager.IMPORTANCE_HIGH)
                NoticeKind.NEWS -> NotificationChannel("news", "New recordings and exercises", NotificationManager.IMPORTANCE_DEFAULT)
                NoticeKind.ACCOUNT -> NotificationChannel("account", "Connection problems", NotificationManager.IMPORTANCE_DEFAULT)
            }

        /** Sets an alarm for each of [reminders]; setting one again replaces it. */
        fun arm(
            context: Context,
            reminders: List<Reminder>,
        ) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            reminders.forEach { r -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pending(context, r.key, r)) }
        }

        /** After a reboot: the reminders planned before it that still lie ahead. */
        fun planned(context: Context): List<Reminder> {
            val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PLANNED, null) ?: return emptyList()
            val now = System.currentTimeMillis()
            return runCatching {
                val a = JSONArray(json)
                (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    Reminder(
                        o.getString("key"),
                        o.getLong("at"),
                        o.getString("title"),
                        o.getString("text"),
                        o.getString("task"),
                        o.optString("link").takeIf { it.isNotEmpty() },
                    )
                }
            }.getOrDefault(emptyList()).filter { it.at > now }
        }

        private fun encode(reminders: List<Reminder>) =
            JSONArray(
                reminders.map {
                    JSONObject()
                        .put("key", it.key)
                        .put("at", it.at)
                        .put("title", it.title)
                        .put("text", it.text)
                        .put("task", it.taskId)
                        .put("link", it.link.orEmpty())
                },
            ).toString()

        private fun pending(
            context: Context,
            key: String,
            r: Reminder?,
        ): PendingIntent {
            val intent =
                Intent(context, ReminderReceiver::class.java).apply {
                    action = "app.tumplanner.REMINDER:$key"
                    r?.let { putNotice(Links.of(it)) }
                }
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun Intent.putNotice(n: Notice) {
            putExtra(EXTRA_KIND, n.kind.name)
            putExtra(EXTRA_TAG, n.tag)
            putExtra(EXTRA_TITLE, n.title)
            putExtra(EXTRA_TEXT, n.text)
            putExtra(EXTRA_LINK, n.link)
        }

        fun notice(intent: Intent): Notice? {
            val title = intent.getStringExtra(EXTRA_TITLE) ?: return null
            return Notice(
                NoticeKind.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_KIND) } ?: NoticeKind.DEADLINE,
                intent.getStringExtra(EXTRA_TAG) ?: title,
                title,
                intent.getStringExtra(EXTRA_TEXT).orEmpty(),
                intent.getStringExtra(EXTRA_LINK),
            )
        }

        fun post(
            context: Context,
            n: Notice,
        ) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val channel = channel(n.kind)
            nm.createNotificationChannel(channel)
            // The single channel of earlier versions; its reminders now go to the channels above.
            nm.deleteNotificationChannel("reminders")
            // Tapping opens the app at what the notification is about. One request code per link keeps their extras apart.
            val open =
                PendingIntent.getActivity(
                    context,
                    n.link.hashCode(),
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(EXTRA_LINK, n.link),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val built =
                Notification
                    .Builder(context, channel.id)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(n.title)
                    .setContentText(n.text)
                    .setStyle(Notification.BigTextStyle().bigText(n.text))
                    .setCategory(if (n.kind == NoticeKind.DEADLINE) Notification.CATEGORY_REMINDER else Notification.CATEGORY_STATUS)
                    .setColor(context.getColor(R.color.ic_launcher_background))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
            // Throws SecurityException without POST_NOTIFICATIONS on Android 13+.
            runCatching { nm.notify(n.tag, ID, built) }
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        AndroidNotifier.notice(intent)?.let { AndroidNotifier.post(context, it) }
    }
}

/** Alarms do not survive a reboot; this sets the planned reminders again without waiting for the app to start. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) AndroidNotifier.arm(context, AndroidNotifier.planned(context))
    }
}
