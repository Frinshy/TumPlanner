package app.tumplanner

import app.tumplanner.data.NoticeKind
import app.tumplanner.data.Notifier
import app.tumplanner.data.NotifyAccess
import app.tumplanner.data.TimerNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.io.File

/**
 * Desktop notifications while the app runs: `notify-send` on Linux (libnotify), `osascript` on macOS, the system
 * tray elsewhere (Windows). Reminders need the app open; there is no background service.
 */
fun desktopNotifier(): Notifier {
    val os = System.getProperty("os.name").lowercase()
    val show: ((String, String) -> Unit)? =
        when {
            "linux" in os && onPath("notify-send") -> { t, m -> run("notify-send", "--app-name=TumPlanner", "--icon=tumplanner", t, m) }
            "mac" in os -> { t, m -> run("osascript", "-e", "display notification ${quote(m)} with title ${quote(t)}") }
            SystemTray.isSupported() -> tray()
            else -> null
        }
    return TimerNotifier(
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
        System::currentTimeMillis,
        accessNow = { if (show != null) NotifyAccess.ALLOWED else NotifyAccess.UNSUPPORTED },
        display = { n ->
            // Deadlines say which task in the title; the others need the app's name to place them.
            val title = if (n.kind == NoticeKind.DEADLINE) "Due soon: ${n.title}" else n.title
            show?.invoke(title, n.text)
        },
    )
}

private fun run(vararg cmd: String) {
    runCatching { ProcessBuilder(*cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() }
}

private fun onPath(cmd: String) =
    System
        .getenv("PATH")
        .orEmpty()
        .split(File.pathSeparator)
        .any { File(it, cmd).canExecute() }

/** AppleScript string literal. */
private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

private fun tray(): (String, String) -> Unit {
    val icon by lazy {
        TrayIcon(BufferedImage(ICON_PX, ICON_PX, BufferedImage.TYPE_INT_ARGB), "TumPlanner").also {
            it.isImageAutoSize = true
            SystemTray.getSystemTray().add(it)
        }
    }
    return { t, m -> runCatching { icon.displayMessage(t, m, TrayIcon.MessageType.INFO) } }
}

private const val ICON_PX = 16
