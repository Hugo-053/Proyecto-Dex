package dev.androiddex.feature.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class PairingLinkTest {

    @Test
    fun `builds the https pairing url with the pin in the fragment`() {
        assertEquals(
            "https://192.168.1.139:8765/#123456",
            PairingLink.build("https", "192.168.1.139", 8765, "123456"),
        )
    }

    @Test
    fun `keeps http only when explicitly requested`() {
        assertEquals(
            "http://10.0.2.15:8765/#0000",
            PairingLink.build("http", "10.0.2.15", 8765, "0000"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects a blank host`() {
        PairingLink.build("https", "  ", 8765, "123456")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects an invalid port`() {
        PairingLink.build("https", "192.168.1.139", 70000, "123456")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects a blank pin`() {
        PairingLink.build("https", "192.168.1.139", 8765, " ")
    }
}
