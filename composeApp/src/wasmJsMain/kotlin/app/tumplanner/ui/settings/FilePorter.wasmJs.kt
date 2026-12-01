@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.tumplanner.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/** A download for saving, a hidden file input for reading. */
@Composable
actual fun rememberFilePorter(): FilePorter =
    remember {
        object : FilePorter {
            override fun save(
                name: String,
                text: String,
            ) = download(name, text)

            override fun open(onText: (String) -> Unit) = pickText { onText(it) }
        }
    }

private fun download(
    name: String,
    text: String,
): Unit =
    js(
        """{
        var url = URL.createObjectURL(new Blob([text], { type: 'application/json' }));
        var a = document.createElement('a');
        a.href = url; a.download = name; document.body.appendChild(a); a.click(); a.remove();
        setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    }""",
    )

private fun pickText(onText: (String) -> Unit): Unit =
    js(
        """{
        var input = document.createElement('input');
        input.type = 'file'; input.accept = '.json,application/json';
        input.onchange = function () {
            var f = input.files && input.files[0];
            if (f) f.text().then(function (t) { onText(t); });
        };
        input.click();
    }""",
    )
