package com.dstresdf

import kotlin.concurrent.thread

object MemoryLoad {
    @Volatile
    private var buffer: ByteArray? = null

    fun start(): Thread {
        return thread(isDaemon = true, name = "MemoryLoad") {
            try {
                while (!Thread.currentThread().isInterrupted) {
                    buffer = ByteArray(256 * 1024)
                    Thread.sleep(2)
                }
            } catch (_: InterruptedException) {
                println("Memory load stopped")
            }
        }
    }
}