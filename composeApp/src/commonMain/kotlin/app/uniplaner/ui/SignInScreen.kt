package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import app.uniplaner.data.AppModel
import app.uniplaner.data.authMessage
import kotlinx.coroutines.launch

/** Supabase email and password. Google sign-in comes once the OAuth client IDs exist. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SignInScreen(model: AppModel) {
    var email by remember { mutableStateOf("") }
    val password = rememberTextFieldState()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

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
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                message = authMessage(e)
            } finally {
                busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = FORM_WIDTH.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("UniPlaner", style = MaterialTheme.typography.displaySmall)
            Text("Sign in to sync your timetable, deadlines and tasks.", style = MaterialTheme.typography.bodyLarge)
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
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { submit(signUp = false) }, enabled = !busy) { Text("Sign in") }
                TextButton(onClick = { submit(signUp = true) }, enabled = !busy) { Text("Create account") }
                if (busy) LoadingIndicator()
            }
            Text(
                "This is your UniPlaner account, not your TUM login. UniPlaner never asks for your TUM password.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val FORM_WIDTH = 420
