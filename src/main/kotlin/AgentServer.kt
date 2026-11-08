package com.dstresdf

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.BlockingQueue

fun startAgentServer(messages: BlockingQueue<String>) {
    val server = HttpServer.create(
        InetSocketAddress("127.0.0.1", 8085),
        0
    )

    server.createContext("/codex") { exchange ->
        exchange.use {
            if (exchange.requestMethod != "POST") {
                exchange.sendResponseHeaders(405, -1)
                return@createContext
            }

            val input = exchange.requestBody
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }

            val text = CodexHook.readText(input).trim()
            if (text.isNotEmpty()) {
                messages.offer(text)
                println("Notification queued")
            }
            exchange.sendResponseHeaders(204, -1)
        }
    }

    Runtime.getRuntime().addShutdownHook(Thread {
        server.stop(0)
    })

    server.start()
    println("Waiting Codex at http://127.0.0.1:8085/codex")
}