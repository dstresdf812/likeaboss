package com.dstresdf

import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.DatagramChannel
import kotlin.random.Random

object RtpSender {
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

    fun send(
        samples: ShortArray,
        localHost: String,
        destination: InetSocketAddress,
        statsEnabled: Boolean,
        stressEnabled: Boolean
    ) {
        DatagramChannel
            .open()
            .bind(InetSocketAddress(localHost, 4000))
            .use({ channel ->
                val packetCount = (samples.size + 159) / 160
                val stats = if (statsEnabled) RtpStats(packetCount) else null
                val gcMonitor = if (statsEnabled) GcMonitor() else null
                val loadThread = if (stressEnabled) MemoryLoad.start() else null
                var offset = 0
                var nextSend = System.nanoTime()
                try {
                    while (offset < samples.size && !Thread.currentThread().isInterrupted) {
                        val packet = createPacket(samples, offset)
                        val actualTime = if (statsEnabled) System.nanoTime() else 0L

                        channel.send(packet, destination)
                        stats?.record(nextSend, actualTime)

                        offset += 160

                        nextSend += 20_000_000
                        val sleepTime = nextSend - System.nanoTime()
                        if (sleepTime > 0) {
                            Thread.sleep(sleepTime / 1_000_000, (sleepTime % 1_000_000).toInt())
                        }
                    }
                } finally {
                    loadThread?.interrupt()
                    gcMonitor?.printSummary()
                    stats?.printSummary()
                    stats?.saveCsv("rtp_stats_${System.currentTimeMillis()}.csv")
                }
            })
    }
}