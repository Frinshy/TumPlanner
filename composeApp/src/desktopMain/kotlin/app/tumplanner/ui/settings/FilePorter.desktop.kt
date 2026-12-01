package app.tumplanner.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.SwingUtilities

/** The system's file dialog (AWT), on the AWT thread. */
@Composable
actual fun rememberFilePorter(): FilePorter =
    remember {
        object : FilePorter {
            override fun save(
                name: String,
                text: String,
            ) = SwingUtilities.invokeLater {
                val d = FileDialog(null as Frame?, "Save backup", FileDialog.SAVE).apply { file = name }
                d.isVisible = true
                val file = d.file ?: return@invokeLater
                File(d.directory, file).writeText(text)
            }

            override fun open(onText: (String) -> Unit) =
                SwingUtilities.invokeLater {
                    val d =
                        FileDialog(null as Frame?, "Import backup", FileDialog.LOAD).apply {
                            setFilenameFilter {
                                _,
                                n,
                                ->
                                n.endsWith(".json")
                            }
                        }
                    d.isVisible = true
                    val file = d.file ?: return@invokeLater
                    val text = File(d.directory, file).readText()
                    onText(text)
                }
        }
    }
