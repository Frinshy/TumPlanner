package app.uniplaner.server

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class FileLinksTest {
    @Test
    fun linksResolveUntilTheyExpire() {
        var t = 1_000L
        val links = FileLinks(ttlMs = 100, now = { t })
        val target = FileLinks.Target(UUID.randomUUID(), 10280)
        val (a, expires) = links.create(target)
        val (b, _) = links.create(target)
        assertNotEquals(a, b)
        assertEquals(1_100L, expires)
        assertEquals(target, links.resolve(a))
        assertNull(links.resolve("guess"))
        t = 1_100L
        assertNull(links.resolve(a))
    }
}
