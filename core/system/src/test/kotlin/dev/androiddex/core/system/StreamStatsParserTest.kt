package dev.androiddex.core.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamStatsParserTest {

    @Test
    fun `parses the helper stats line`() {
        val stats = requireNotNull(
            StreamStatsParser.parse(
                "connected=1 uptime=3661 connections=3 frames=1200 bytes=9000000 " +
                    "fps=24 bitrate=8000000 measured=6500000",
            ),
        )

        assertTrue(stats.connected)
        assertEquals(3661L, stats.uptimeSeconds)
        assertEquals(3L, stats.connections)
        assertEquals(1200L, stats.frames)
        assertEquals(9_000_000L, stats.bytes)
        assertEquals(24, stats.fps)
        assertEquals(8_000_000, stats.bitrate)
        assertEquals(6_500_000, stats.measuredBitrate)
    }

    @Test
    fun `accepts boolean connected values`() {
        val idle = requireNotNull(
            StreamStatsParser.parse(
                "connected=false uptime=0 connections=0 frames=0 bytes=0 " +
                    "fps=0 bitrate=8000000 measured=0",
            ),
        )

        assertFalse(idle.connected)
    }

    @Test
    fun `rejects incomplete or corrupt lines`() {
        assertNull(StreamStatsParser.parse(""))
        assertNull(StreamStatsParser.parse("connected=1 uptime=10"))
        assertNull(
            StreamStatsParser.parse(
                "connected=maybe uptime=10 connections=1 frames=1 bytes=1 " +
                    "fps=1 bitrate=1 measured=1",
            ),
        )
        assertNull(
            StreamStatsParser.parse(
                "connected=1 uptime=10 connections=x frames=1 bytes=1 " +
                    "fps=1 bitrate=1 measured=1",
            ),
        )
    }
}
