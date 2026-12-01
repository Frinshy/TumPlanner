package app.tumplanner.ui.settings

import androidx.compose.runtime.Composable

/** Saving a text file where the user picks, and reading one they pick. Each platform has its own picker. */
interface FilePorter {
    /** Asks where to save [text] as [name]. */
    fun save(
        name: String,
        text: String,
    )

    /** Asks for a file and hands its text to [onText]; nothing happens when the user cancels. */
    fun open(onText: (String) -> Unit)
}

@Composable
expect fun rememberFilePorter(): FilePorter
