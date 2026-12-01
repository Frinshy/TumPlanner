package app.tumplanner.data

actual val deviceName: String =
    System.getProperty("os.name").orEmpty().let {
        when {
            it.startsWith("Windows") -> "Windows"
            it.startsWith("Mac") -> "macOS"
            it.isNotBlank() -> it
            else -> "Desktop"
        }
    }
