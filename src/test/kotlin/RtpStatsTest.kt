package com.dstresdf

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import kotlin.test.*

class RtpStatsTest {
    @Test
    fun partialCaptureExportsOnlySentPackets(@TempDir dir: Path) {
        val stats = RtpStats(10)
        val file = dir.resolve("stats.csv").toFile()
        val start = System.nanoTime()
        stats.record(start, start + 500_000)
        stats.record(start + 20_000_000, start + 21_000_000)
        stats.record(start + 40_000_000, start + 39_000_000)
        stats.saveCsv(file.path)
        val rows = file.readLines()
        assertEquals(4, rows.size)
        assertEquals("packet,planned_ms,actual_ms,deviation_ms,interval_ms,jitter_ms,jvm_ms", rows.first())
        assertEquals("0,0.0,0.5,0.5,,", rows[1].substringBeforeLast(','))
        assertEquals("1,20.0,21.0,1.0,20.5,0.5", rows[2].substringBeforeLast(','))
        assertEquals("2,40.0,39.0,-1.0,18.0,2.0", rows[3].substringBeforeLast(','))
        val times = rows.drop(1).map { it.substringAfterLast(',').toDouble() }
        assertEquals(20.5, times[1] - times[0], 0.000001)
    }

    @Test
    fun emptyCaptureCreatesNoFile(@TempDir dir: Path) {
        val file = dir.resolve("empty.csv").toFile()
        RtpStats(0).saveCsv(file.path)
        assertFalse(file.exists())
    }

    @Test
    @ResourceLock(Resources.SYSTEM_OUT)
    fun summaryUsesNearestRanksAndAbsoluteIntervalErrors() {
        val stats = RtpStats(100)
        repeat(100) { i ->
            val planned = i * 20_000_000L
            stats.record(planned, planned + (100 - i) * 10_000L)
        }
        val output = ByteArrayOutputStream()
        val previous = System.out
        try {
            System.setOut(PrintStream(output))
            stats.printSummary()
        } finally {
            System.setOut(previous)
        }
        val summary = output.toString().replace(',', '.')
        assertContains(summary, "P95 deviation: 0.9500 ms")
        assertContains(summary, "P99 deviation: 0.9900 ms")
        assertContains(summary, "Average jitter: 0.0100 ms")
    }
}
