package com.dstresdf

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class G711Test {
    @Test
    fun encodesPcmAsUnsignedMuLawBytes() {
        val vectors = mapOf(
            -32768 to 0x00, -1000 to 0x4e, -1 to 0x7f,
            0 to 0xff, 123 to 0xf0, 124 to 0xef, 1000 to 0xce, 32767 to 0x80
        )
        for ((pcm, expected) in vectors) {
            assertEquals(expected, G711.encode(pcm.toShort()).toInt() and 0xff, "PCM $pcm")
        }
    }

    @Test
    fun clipsBothEndsOfThePcmRange() {
        assertEquals(G711.encode(32635), G711.encode(Short.MAX_VALUE))
        assertEquals(G711.encode(-32636), G711.encode(Short.MIN_VALUE))
    }
}
