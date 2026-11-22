package app.uniplaner.ui.gallery

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Debug gallery for the T0.6 spike: one section per Expressive component. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun Gallery() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Section("ButtonGroup") {
            ButtonGroup(overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(menuState = it) }) {
                clickableItem(onClick = {}, label = "One")
                clickableItem(onClick = {}, label = "Two")
                clickableItem(onClick = {}, label = "Three")
            }
        }
        Section("FloatingToolbar") {
            HorizontalFloatingToolbar(
                expanded = true,
                floatingActionButton = {
                    FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = {}) { Text("+") }
                },
            ) {
                TextButton(onClick = {}) { Text("Edit") }
                TextButton(onClick = {}) { Text("Share") }
            }
        }
        Section("LoadingIndicator") { LoadingIndicator() }
        Section("Wavy progress") {
            LinearWavyProgressIndicator(progress = { 0.6f })
            CircularWavyProgressIndicator(progress = { 0.6f })
        }
        Section("NavigationSuiteScaffold") {
            Box(Modifier.height(SCAFFOLD_HEIGHT)) {
                var selected by remember { mutableStateOf(0) }
                NavigationSuiteScaffold(
                    navigationSuiteItems = {
                        listOf("Today", "Tasks").forEachIndexed { i, label ->
                            item(selected = selected == i, onClick = { selected = i }, icon = { Text("•") }, label = { Text(label) })
                        }
                    },
                ) { Text("Selected: $selected") }
            }
        }
        Section("ListDetailPaneScaffold") {
            Box(Modifier.height(SCAFFOLD_HEIGHT)) {
                val navigator = rememberListDetailPaneScaffoldNavigator<Nothing>()
                ListDetailPaneScaffold(
                    directive = navigator.scaffoldDirective,
                    value = navigator.scaffoldValue,
                    listPane = { AnimatedPane { Text("List") } },
                    detailPane = { AnimatedPane { Text("Detail") } },
                )
            }
        }
    }
}

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
    content()
}

private val SCAFFOLD_HEIGHT = 240.dp
