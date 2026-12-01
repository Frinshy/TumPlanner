package app.tumplanner.ui.settings

actual val notifyHint: String = "Reminders arrive while TumPlanner is open. The Android app shows them when it is closed too."

actual val unsupportedHint: String =
    "This system has no way to show notifications. On Linux, install libnotify (the notify-send command) and restart TumPlanner."

/** Home-screen widgets and the Quick Settings tile exist only on Android. */
actual val hasWidgets: Boolean = false
