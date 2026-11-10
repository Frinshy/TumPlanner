package app.uniplaner.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class ApplicationTest {
    @Test
    fun health() =
        testApplication {
            application { module() }
            val res = client.get("/health")
            assertEquals(HttpStatusCode.OK, res.status)
            assertEquals("ok", res.bodyAsText())
        }

    @Test
    fun ping() =
        testApplication {
            application { module() }
            assertEquals("""{"status":"ok"}""", client.get("/v1/ping").bodyAsText())
        }
}
