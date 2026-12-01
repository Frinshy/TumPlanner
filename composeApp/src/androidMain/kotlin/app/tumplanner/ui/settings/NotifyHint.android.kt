package app.tumplanner.ui.settings

actual val notifyHint: String = "Reminders arrive even while TumPlanner is closed."

actual val unsupportedHint: String = "This device can't show notifications."

/** Home-screen widgets and the Quick Settings tile exist only on Android. */
actual val hasWidgets: Boolean = true
