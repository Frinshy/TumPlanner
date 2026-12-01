package app.tumplanner.ui.settings

/** Where reminders can fire: Android hands them to the system, desktop and web only while the app is open. */
expect val notifyHint: String

/** Why there are no notifications here, when the platform has none. */
expect val unsupportedHint: String

/** Home-screen widgets and the Quick Settings tile: only Android has them. */
expect val hasWidgets: Boolean
