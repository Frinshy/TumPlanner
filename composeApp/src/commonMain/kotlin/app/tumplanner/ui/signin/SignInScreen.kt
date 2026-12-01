@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.signin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.authMessage
import app.tumplanner.shared.client.ServerAddress
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.ShapeIcon
import app.tumplanner.ui.components.UnencryptedNotice
import kotlinx.coroutines.launch

/** Supabase email and password. Google sign-in comes once the OAuth client IDs exist. */

@Composable
fun SignInScreen(model: AppModel) {
    var email by remember { mutableStateOf("") }
    val password = rememberTextFieldState()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val unencrypted by model.unencrypted.collectAsState()

    fun submit(signUp: Boolean) {
        if (busy || email.isBlank() || password.text.isEmpty()) return
        busy = true
        message = null
        scope.launch {
            try {
                if (signUp &&
                    !model.signUp(email, password.text.toString())
                ) {
                    message = "Check your inbox to confirm the address, then sign in."
                }
                if (!signUp) model.signIn(email, password.text.toString())
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (
                // Throwable: Ktor's JS/Wasm engine reports network failures as kotlin.Error, not Exception.
                @Suppress("TooGenericExceptionCaught") e: Throwable,
            ) {
                message = authMessage(e)
            } finally {
                busy = false
            }
        }
    }

    val wide = !LocalWindowClass.current.compact
    val form: @Composable () -> Unit = {
        Column(Modifier.widthIn(max = FORM_WIDTH.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!wide) Brand(compact = true)
            Text(
                "Sign in",
                style = MaterialTheme.typography.headlineMediumEmphasized,
                modifier = Modifier.padding(top = 8.dp),
            )
            // Before the password is typed, not after.
            if (unencrypted) UnencryptedNotice()
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedSecureTextField(
                state = password,
                label = { Text("Password") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                onKeyboardAction = { submit(signUp = false) },
                modifier = Modifier.fillMaxWidth(),
            )
            message?.let {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.errorContainer) {
                    Text(it, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(16.dp))
                }
            }
            Button(
                onClick = { submit(signUp = false) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight),
                shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
                contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
            ) {
                if (busy) {
                    LoadingIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("Sign in", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
                }
            }
            OutlinedButton(
                onClick = { submit(signUp = true) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight),
                shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
            ) { Text("Create account", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight)) }
            Text(
                "This is your TumPlanner account, not your TUM login. TumPlanner never asks for your TUM password.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ServerChooser(model, enabled = !busy)
        }
    }
    if (wide) {
        // Brand on a tinted pane, the form beside it: the same pane look as the rest of the app.
        Row(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .systemBarsPadding()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                Modifier.weight(1f).fillMaxHeight(),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) { Box(Modifier.padding(48.dp), contentAlignment = Alignment.CenterStart) { Brand(compact = false) } }
            Surface(Modifier.weight(1f).fillMaxHeight(), shape = MaterialTheme.shapes.extraLarge) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(48.dp),
                    contentAlignment = Alignment.Center,
                ) { form() }
            }
        }
    } else {
        Box(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) { form() }
    }
}

/**
 * Which TumPlanner server to use. Shows the current one; editing checks the new address before switching.
 * Address and port are separate fields; an empty address keeps the default server's.
 */
@Composable
private fun ServerChooser(
    model: AppModel,
    enabled: Boolean,
) {
    val server by model.server.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val default = remember(model.defaultServer) { runCatching { ServerAddress.of(model.defaultServer) }.getOrNull() }

    fun apply() {
        if (checking) return
        checking = true
        error = null
        scope.launch {
            try {
                val url =
                    when {
                        address.isBlank() && port.isBlank() -> ""
                        else -> ServerAddress(address.ifBlank { default?.address ?: model.defaultServer }, port).toUrl()
                    }
                model.setServer(url)
                editing = false
            } catch (e: IllegalArgumentException) {
                error = e.message
            } finally {
                checking = false
            }
        }
    }

    if (!editing) {
        TextButton(
            onClick = {
                val current = runCatching { ServerAddress.of(server) }.getOrNull()
                address = current?.address ?: server
                port = current?.port.orEmpty()
                error = null
                editing = true
            },
            enabled = enabled,
        ) { Text("Server: $server", style = MaterialTheme.typography.bodySmall) }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("Server address") },
                placeholder = { Text(default?.address ?: model.defaultServer) },
                isError = error != null,
                singleLine = true,
                enabled = !checking,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = port,
                onValueChange = { v -> port = v.filter { it.isDigit() }.take(PORT_DIGITS) },
                label = { Text("Port") },
                placeholder = { Text(default?.port.orEmpty()) },
                isError = error != null,
                singleLine = true,
                enabled = !checking,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { apply() }),
                modifier = Modifier.width(PORT_FIELD_WIDTH.dp),
            )
        }
        Text(
            error
                ?: "Leave both empty for the default server. No http:// or https:// means http://. Empty port: 80 for http, 443 for https.",
            style = MaterialTheme.typography.bodySmall,
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { editing = false }, enabled = !checking) { Text("Cancel") }
            Button(onClick = ::apply, enabled = !checking) {
                if (checking) {
                    LoadingIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("Use server")
                }
            }
        }
    }
}

private const val PORT_DIGITS = 5
private const val PORT_FIELD_WIDTH = 112

/** The app's mark and what it does. */
@Composable
private fun Brand(compact: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 24.dp)) {
        ShapeIcon(
            Icons.Rounded.School,
            MaterialShapes.Cookie12Sided,
            if (compact) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary,
            if (compact) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onPrimary,
            size = if (compact) 88.dp else 128.dp,
        )
        Text(
            "TumPlanner",
            style = if (compact) MaterialTheme.typography.displaySmallEmphasized else MaterialTheme.typography.displayLargeEmphasized,
            color = if (compact) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            "Timetable, deadlines, recordings and grades from TUM in one place. Sign in to sync them across your devices.",
            style = if (compact) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.headlineSmall,
        )
    }
}

private const val FORM_WIDTH = 420
