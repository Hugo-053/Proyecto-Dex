package dev.androiddex.core.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DexNetworkTest {

    @Test
    fun `prefiere wifi sobre datos moviles`() {
        val ordered = DexNetwork.orderAddresses(
            listOf(
                "ccmni1" to "10.18.179.135",
                "wlan0" to "192.168.1.133",
            ),
        )

        assertEquals(listOf("192.168.1.133", "10.18.179.135"), ordered)
    }

    @Test
    fun `prioriza las redes locales sobre los datos moviles`() {
        assertTrue(DexNetwork.interfaceRank("wlan0") < DexNetwork.interfaceRank("eth0"))
        assertTrue(DexNetwork.interfaceRank("eth0") < DexNetwork.interfaceRank("rndis0"))
        assertTrue(DexNetwork.interfaceRank("rndis0") < DexNetwork.interfaceRank("rmnet_data0"))
        assertTrue(DexNetwork.interfaceRank("wlan0") < DexNetwork.interfaceRank("ccmni1"))
    }

    @Test
    fun `las interfaces desconocidas quedan entre la red local y los datos moviles`() {
        val unknown = DexNetwork.interfaceRank("dummy0")

        assertTrue(unknown > DexNetwork.interfaceRank("wlan0"))
        assertTrue(unknown < DexNetwork.interfaceRank("ccmni1"))
    }

    @Test
    fun `no falla con nombres vacios ni nulos`() {
        assertEquals(5, DexNetwork.interfaceRank(null))
        assertEquals(5, DexNetwork.interfaceRank("  "))
    }

    @Test
    fun `elimina duplicados conservando una sola entrada`() {
        val ordered = DexNetwork.orderAddresses(
            listOf(
                "ccmni1" to "192.168.1.133",
                "wlan0" to "192.168.1.133",
                "wlan0" to "192.168.1.100",
            ),
        )

        assertEquals(listOf("192.168.1.100", "192.168.1.133"), ordered)
    }
}
