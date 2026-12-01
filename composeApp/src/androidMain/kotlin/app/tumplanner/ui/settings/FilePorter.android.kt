package app.tumplanner.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** The system's document picker (Storage Access Framework): Downloads, Drive, anything the user has. */
@Composable
actual fun rememberFilePorter(): FilePorter {
    val context = LocalContext.current
    val pending = remember { arrayOfNulls<String>(1) }
    val reader = remember { arrayOfNulls<(String) -> Unit>(1) }
    val create =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val text = pending[0]
            pending[0] = null
            if (uri != null && text != null) {
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            }
        }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val onText = reader[0]
            reader[0] = null
            if (uri != null && onText != null) {
                context.contentResolver.openInputStream(uri)?.use { onText(it.readBytes().toString(Charsets.UTF_8)) }
            }
        }
    return remember {
        object : FilePorter {
            override fun save(
                name: String,
                text: String,
            ) {
                pending[0] = text
                create.launch(name)
            }

            override fun open(onText: (String) -> Unit) {
                reader[0] = onText
                pick.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        }
    }
}
