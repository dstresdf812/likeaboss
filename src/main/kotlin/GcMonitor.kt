package com.dstresdf

import java.lang.management.ManagementFactory

class GcMonitor {
    private val collectors = ManagementFactory.getGarbageCollectorMXBeans()
    private val startCounts = collectors.map { it.collectionCount }
    private val startTimes = collectors.map { it.collectionTime }

    fun printCollectors() {
        for (collector in collectors) {
            println("GC name: ${collector.name}")
            println("Collections: ${collector.collectionCount}")
            println("Collection time: ${collector.collectionTime} ms")
        }
    }


    fun printSummary() {
        println("========== GC STATISTICS ==========")

        for ((index, collector) in collectors.withIndex()) {
            val count = collector.collectionCount - startCounts[index]
            val time = collector.collectionTime - startTimes[index]

            println("GC name: ${collector.name}")
            println("Collections: $count")
            println("Collection time: $time ms")
        }

        println("===================================")
    }
}