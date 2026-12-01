package app.tumplanner.ui.settings

actual val notifyHint: String = "Reminders arrive while this tab is open. The Android app shows them when it is closed too."

actual val unsupportedHint: String = "This browser can't show notifications."

/** Home-screen widgets and the Quick Settings tile exist only on Android. */
actual val hasWidgets: Boolean = false
