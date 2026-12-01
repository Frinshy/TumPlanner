package app.tumplanner.data

import android.os.Build

actual val deviceName: String = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
