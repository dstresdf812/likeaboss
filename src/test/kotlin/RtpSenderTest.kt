package com.dstresdf

import org.junit.jupiter.api.Test
import kotlin.test.*

class RtpSenderTest {
    @Test
    fun advancesSequenceAndTimestampAndMarksOnlyFirstPacket() {
        val samples = ShortArray(320)
        val first = RtpSender.createPacket(samples, 0, true)
        val next = RtpSender.createPacket(samples, 160, true)
        assertEquals(172, first.remaining())
        assertEquals(0x80, first.get(0).toInt() and 0xff)
        assertEquals(0x80, first.get(1).toInt() and 0xff)
        assertEquals(0, next.get(1).toInt())
        assertEquals((first.getShort(2) + 1).toShort(), next.getShort(2))
        assertEquals(first.getInt(4) + 160, next.getInt(4))
        assertEquals(first.getInt(8), next.getInt(8))
    }

    @Test
    fun padsLastPacketWithMuLawSilenceEvenAfterBufferReuse() {
        val samples = ShortArray(161) { 1000 }
        samples[160] = -1000
        val first = RtpSender.createPacket(samples, 0, false)
        first.position(first.limit())
        val last = RtpSender.createPacket(samples, 160, false)
        assertSame(first, last)
        assertEquals(172, last.remaining())
        assertEquals(0x4e.toByte(), last.get(12))
        for (i in 13 until 172) assertEquals(0xff.toByte(), last.get(i))
    }

    @Test
    fun allocationModeChangesBufferIdentityButPreservesPayload() {
        val samples = ShortArray(160) { (it * 401).toShort() }
        val shared = RtpSender.createPacket(samples, 0, false)
        val fresh = RtpSender.createPacket(samples, 0, true)
        assertNotSame(shared, fresh)
        assertNotSame(fresh, RtpSender.createPacket(samples, 0, true))
        assertEquals(shared.slice(12, 160), fresh.slice(12, 160))
    }
}
