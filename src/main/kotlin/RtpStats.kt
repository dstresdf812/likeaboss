package com.dstresdf

import kotlin.math.abs
import kotlin.math.ceil
import java.io.File
import java.lang.management.ManagementFactory

class RtpStats(packetCount: Int) {
    private val plannedTimes = LongArray(packetCount)
    private val actualTimes = LongArray(packetCount)
    private var count = 0
    private val runtime = ManagementFactory.getRuntimeMXBean()
    private val jvmStartNanos = System.nanoTime() - runtime.uptime * 1_000_000L

    fun record(plannedTime: Long, actualTime: Long) {
        plannedTimes[count] = plannedTime
        actualTimes[count] = actualTime
        count++
    }

    private fun deviationMs(index: Int): Double {
        return (actualTimes[index] - plannedTimes[index]) / 1_000_000.0
    }

    private fun intervalMs(index: Int): Double {
        return (actualTimes[index] - actualTimes[index - 1]) / 1_000_000.0
    }

    private fun averageJitterMs(): Double {
        if (count < 2) return 0.0

        var sum = 0.0

        for (i in 1 until count) {
            sum += abs(intervalMs(i) - 20.0)
        }

        return sum / (count - 1)
    }

    private fun percentile(sorted: DoubleArray, p: Double): Double {
        val index = ceil(sorted.size * p).toInt() - 1
        return sorted[index]
    }

    fun printSummary() {
        if (count < 2) return

        val deviations = DoubleArray(count) { abs(deviationMs(it)) }
        val intervals = DoubleArray(count - 1) { intervalMs(it + 1) }
        deviations.sort()
        println("========== RTP STATISTICS ==========")
        println("Packets sent: $count")
        println("Average interval: %.4f ms".format(intervals.average()))
        println("Min interval: %.4f ms".format(intervals.min()))
        println("Max interval: %.4f ms".format(intervals.max()))
        println("Average deviation: %.4f ms".format(deviations.average()))
        println("Max deviation: %.4f ms".format(deviations.max()))
        println("P95 deviation: %.4f ms".format(percentile(deviations, 0.95)))
        println("P99 deviation: %.4f ms".format(percentile(deviations, 0.99)))
        println("Average jitter: %.4f ms".format(averageJitterMs()))
        println("=====================================")
    }

    fun saveCsv(path: String) {
        if (count == 0) return

        File(path).bufferedWriter().use { writer ->
            writer.write("packet,planned_ms,actual_ms,deviation_ms,interval_ms,jitter_ms,jvm_ms\n")

            val start = plannedTimes[0]

            for (i in 0 until count) {
                val planned = (plannedTimes[i] - start) / 1_000_000.0
                val actual = (actualTimes[i] - start) / 1_000_000.0
                val deviation = deviationMs(i)
                val interval = if (i > 0) intervalMs(i) else null
                val jitter = interval?.let { abs(it - 20.0) }
                val jvmMs = (actualTimes[i] - jvmStartNanos) / 1_000_000.0
                writer.write(
                    "$i,$planned,$actual,$deviation,${interval ?: ""},${jitter ?: ""},$jvmMs\n"
                )
            }
        }

        println("Statistics saved to $path")
    }
}