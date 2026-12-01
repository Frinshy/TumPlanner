@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.lectures

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.Download
import app.tumplanner.shared.model.LectureView
import app.tumplanner.ui.components.SwitchRow
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.fmt

/** "Saved offline", "Downloading 42 %": a short state for a lecture's details line; null when not saved. */
fun Download.label(): String =
    when (state) {
        Download.State.DONE -> "Saved offline"
        Download.State.DOWNLOADING -> "Downloading ${(progress * PERCENT).toInt()} %"
        Download.State.QUEUED -> "Waiting to download"
        Download.State.FAILED -> "Download failed"
    }

/** Download, its progress, or remove it again; nothing where the platform cannot save recordings. */
@Composable
fun DownloadButton(
    model: AppModel,
    lecture: LectureView,
) {
    if (!model.offline.supported || lecture.stream == null) return
    val downloads by model.offline.downloads.collectAsState()
    val d = downloads[lecture.id]
    val text =
        when (d?.state) {
            null -> "Download for offline"
            Download.State.DONE -> "Remove download"
            Download.State.FAILED -> "Download failed: try again"
            else -> "Stop download"
        }
    Tip(text) {
        IconButton(onClick = {
            when (d?.state) {
                null -> model.download(lecture)
                Download.State.FAILED -> {
                    model.removeDownload(lecture)
                    model.download(lecture)
                }
                else -> model.removeDownload(lecture)
            }
        }) {
            when (d?.state) {
                null -> Icon(Icons.Rounded.Download, text)
                Download.State.DONE -> Icon(Icons.Rounded.DownloadDone, text, tint = MaterialTheme.colorScheme.primary)
                Download.State.FAILED -> Icon(Icons.Rounded.ErrorOutline, text, tint = MaterialTheme.colorScheme.error)
                Download.State.QUEUED -> CircularProgressIndicator(Modifier.size(PROGRESS), strokeWidth = 2.dp)
                Download.State.DOWNLOADING ->
                    CircularProgressIndicator(progress = { d.progress }, modifier = Modifier.size(PROGRESS), strokeWidth = 2.dp)
            }
        }
    }
}

/** Settings: what is saved on this device, and whether watched recordings go by themselves. */
@Composable
fun DownloadSettings(model: AppModel) {
    val downloads by model.offline.downloads.collectAsState()
    val auto by model.autoRemoveDownloads.collectAsState()
    val saved = downloads.values.filter { it.state == Download.State.DONE }
    val bytes = downloads.values.sumOf { it.bytes }
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, 2),
            colors = groupColors(),
            supportingContent = {
                Text(
                    if (downloads.isEmpty()) {
                        "Save recordings from the player or the lecture list to watch without a network."
                    } else {
                        "${saved.size} saved · ${megabytes(bytes)}"
                    },
                )
            },
            trailingContent =
                if (downloads.isNotEmpty()) {
                    {
                        TextButton(onClick = { downloads.keys.forEach(model.offline::remove) }) { Text("Remove all") }
                    }
                } else {
                    null
                },
        ) { Text("Saved recordings") }
        SwitchRow(
            "Remove once watched",
            auto,
            model::setAutoRemoveDownloads,
            ListItemDefaults.segmentedShapes(1, 2),
            "Frees the space after you finish a recording.",
        )
    }
}

private fun megabytes(bytes: Long): String {
    val mb = bytes / BYTES_PER_MB
    return if (mb >= MB_PER_GB) "${(mb / MB_PER_GB).fmt(1)} GB" else "${mb.fmt(0)} MB"
}

private const val PERCENT = 100
private const val BYTES_PER_MB = 1024.0 * 1024.0
private const val MB_PER_GB = 1024.0
private val PROGRESS = 24.dp
