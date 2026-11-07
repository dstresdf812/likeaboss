package com.dstresdf

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

class RtpSender {
    private val packet = ByteBuffer.allocate(172).order(ByteOrder.BIG_ENDIAN)
    private var sequence = Random.nextInt(65536)
    private var timestamp = Random.nextInt()
    private val ssrc = Random.nextInt()

    fun createPacket(samples: ShortArray, offset: Int): ByteBuffer {
        packet.clear()
        packet.put(0x80.toByte()) // RTP version 2
        packet.put(if (offset == 0) 0x80.toByte() else 0.toByte()) // Marker + PT=0
        packet.putShort(sequence.toShort())
        packet.putInt(timestamp)
        packet.putInt(ssrc)

        for (i in 0 until 160) {
            val index = offset + i
            val sample = if (index < samples.size) samples[index] else 0.toShort()
            val encodedSample = G711.encode(sample)
            packet.put(encodedSample)
        }

        sequence = (sequence + 1) % 65536
        timestamp += 160

        packet.flip()
        return packet
    }
}