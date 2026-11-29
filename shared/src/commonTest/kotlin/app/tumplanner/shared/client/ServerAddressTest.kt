package app.tumplanner.shared.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ServerAddressTest {
    private fun url(
        address: String,
        port: String = "",
    ) = ServerAddress(address, port).toUrl()

    @Test
    fun buildsUrls() {
        assertEquals("http://192.168.1.10", url("192.168.1.10"))
        assertEquals("http://192.168.1.10:8080", url("192.168.1.10", "8080"))
        assertEquals("https://uni.example.com", url("https://uni.example.com/"))
        assertEquals("https://uni.example.com:8443/api", url(" https://uni.example.com/api ", "8443"))
        assertEquals("http://[::1]:8080", url("[::1]", "8080"))
    }

    @Test
    fun portFieldWinsOverPortInAddress() {
        assertEquals("http://host:8080", url("host:8080"))
        assertEquals("http://host:9000", url("host:8080", "9000"))
        assertEquals("http://[::1]:9000", url("[::1]:8080", "9000"))
    }

    @Test
    fun rejectsBadInput() {
        assertFailsWith<IllegalArgumentException> { url("host", "http") }
        assertFailsWith<IllegalArgumentException> { url("host", "70000") }
        assertFailsWith<IllegalArgumentException> { url("ftp://host") }
        assertFailsWith<IllegalArgumentException> { url("") }
        assertFailsWith<IllegalArgumentException> { url("my host") }
    }

    @Test
    fun splitsStoredUrl() {
        assertEquals(ServerAddress("http://192.168.1.10", "8080"), ServerAddress.of("http://192.168.1.10:8080"))
        assertEquals(ServerAddress("https://uni.example.com/api", ""), ServerAddress.of("https://uni.example.com/api"))
        assertEquals(ServerAddress("http://[::1]", "8080"), ServerAddress.of("http://[::1]:8080"))
    }
}
