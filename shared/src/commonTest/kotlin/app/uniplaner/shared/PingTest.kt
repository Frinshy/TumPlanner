package app.uniplaner.shared

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class PingTest {
    @Test
    fun roundTrip() {
        val json = Json.encodeToString(PingResponse.serializer(), PingResponse("ok"))
        assertEquals("""{"status":"ok"}""", json)
        assertEquals(PingResponse("ok"), Json.decodeFromString(PingResponse.serializer(), json))
    }
}
