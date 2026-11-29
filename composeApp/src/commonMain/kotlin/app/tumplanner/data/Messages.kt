package app.tumplanner.data

import app.tumplanner.shared.client.AuthError
import app.tumplanner.shared.model.Source
import io.ktor.client.request.get
import kotlinx.datetime.plus

/** A one-off message for the snackbar, with an optional action such as "Undo". Errors stay longer. */
data class Message(
    val text: String,
    val action: String? = null,
    val onAction: (() -> Unit)? = null,
    val error: Boolean = false,
)

val Source.label: String
    get() =
        when (this) {
            Source.TUMONLINE -> "TUMonline"
            Source.MOODLE -> "Moodle"
            Source.ARTEMIS -> "Artemis"
            Source.TUMLIVE -> "TUM Live"
            Source.OBSIDIAN -> "Obsidian"
            Source.GOODNOTES -> "GoodNotes"
            Source.USER -> "Own"
        }

/** Turns sign-in failures into text for the form. */
fun authMessage(e: Throwable): String =
    if (e is AuthError) e.message ?: "Sign-in failed" else "Can't reach Supabase. Check your connection."
