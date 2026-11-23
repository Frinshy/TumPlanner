package app.uniplaner.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel

private enum class Dest(
    val label: String,
    val icon: ImageVector,
) {
    TODAY("Today", Icons.Filled.Home),
    CALENDAR("Calendar", Icons.Filled.DateRange),
    TASKS("To-do", Icons.Filled.CheckCircle),
    COURSES("Courses", Icons.AutoMirrored.Filled.List),
    PROGRESS("Progress", Icons.Filled.Star),
    CONNECT("Connections", Icons.Filled.Settings),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainScreen(model: AppModel) {
    var dest by rememberSaveable { mutableStateOf(Dest.TODAY) }
    val snackbar = remember { SnackbarHostState() }
    val sync by model.sync.collectAsState()
    LaunchedEffect(model) { model.messages.collect { snackbar.showSnackbar(it) } }

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            Dest.entries.forEach { d ->
                item(selected = d == dest, onClick = { dest = d }, icon = { Icon(d.icon, null) }, label = { Text(d.label) })
            }
        },
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(dest.label)
                            syncLine(sync)?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                        }
                    },
                    actions = {
                        if (sync.running) {
                            LoadingIndicator(Modifier.size(40.dp).padding(8.dp))
                        } else {
                            IconButton(onClick = model::requestSync) { Icon(Icons.Filled.Refresh, "Sync now") }
                        }
                    },
                )
            },
        ) { padding ->
            val m = Modifier.padding(padding)
            when (dest) {
                Dest.TODAY -> TodayScreen(model, m)
                Dest.CALENDAR -> CalendarScreen(model, m)
                Dest.TASKS -> TasksScreen(model, m)
                Dest.COURSES -> CoursesScreen(model, m)
                Dest.PROGRESS -> ProgressScreen(model, m)
                Dest.CONNECT -> ConnectorsScreen(model, m)
            }
        }
    }
}

private fun syncLine(s: app.uniplaner.data.SyncStatus): String? {
    val pending = if (s.pending > 0) "${s.pending} change(s) not synced yet" else null
    return listOfNotNull(s.error, pending).joinToString(" · ").ifEmpty { null }
}
