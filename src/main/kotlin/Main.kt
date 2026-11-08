package com.dstresdf

import java.io.File
import java.lang.Thread.sleep

fun main() {
    val samples = Audio.readWav(File("tri.wav"))

    val client = SipClient(
        "192.168.50.1", 5062,
        "192.168.50.2", 5060
    )

    client.startCall()
    println("INVITE sent")
    while (true) {
        if (client.isAudioFinished()) {
            client.endCall()
        }
        val response = client.receiveResponse(500) ?: continue

        println("Received: ${response.startLine}")
        if (response.startLine.startsWith("BYE ")) {
            client.replyToBye(response)

            continue
        }
        if (!response.startLine.startsWith("SIP/2.0 ")) {
            continue
        }

        val code = response.startLine.split(" ")[1].toIntOrNull()
            ?: continue

        val cseq = response.headers.find {
            it.first.equals("CSeq", true)
        }?.second ?: continue

        if (cseq.endsWith(" BYE") && code in 200..299) {
            if (client.confirmBye(response)) {
                println("Call ended")
            }
            continue
        }

        if (cseq.endsWith("INVITE", ignoreCase = true)) {
            when (code) {
                in 100..199 -> {
                    if (client.handleCallProgress(response)) {
                        println("Call in progress")
                    }
                }

                in 200..299 -> {
                    if (!client.confirmCall(response)) {
                        continue
                    }

                    println("Call accepted!")
                    kotlin.concurrent.thread {
                        sleep(2000)
                        client.playAudio(samples)
                    }

                    println("SDP телефона:\n${response.body}")
                }

                in 300..699 -> {
                    if (client.handleInviteFailure(response)) {
                        println("Call failed: $code")
                    }
                    continue
                }
            }
        }
    }

}
