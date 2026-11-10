package app.uniplaner.shared

import kotlinx.serialization.Serializable

@Serializable
data class PingResponse(
    val status: String,
)
