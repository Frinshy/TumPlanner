package app.tumplanner.server

import app.tumplanner.server.connectors.redactUrls
import kotlin.test.Test
import kotlin.test.assertEquals

class RedactTest {
    @Test
    fun cutsTokensFromUrlsInTimeoutMessages() {
        val moodle =
            "Request timeout has expired [url=https://www.moodle.tum.de/calendar/export_execute.php?userid=1&authtoken=abc, " +
                "request_timeout=30000 ms]"
        assertEquals(
            "Request timeout has expired [url=https://www.moodle.tum.de/calendar/export_execute.php?…, request_timeout=30000 ms]",
            redactUrls(moodle),
        )
        assertEquals(
            "url=https://campus.tum.de/tumonline/wbservicesbasic.kalender?…]",
            redactUrls("url=https://campus.tum.de/tumonline/wbservicesbasic.kalender?pToken=ABCDEF]"),
        )
    }

    @Test
    fun keepsTextWithoutQueries() {
        assertEquals("HTTP 502", redactUrls("HTTP 502"))
        assertEquals("at https://live.rbg.tum.de/api/progress", redactUrls("at https://live.rbg.tum.de/api/progress"))
    }
}
