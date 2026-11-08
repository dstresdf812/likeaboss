package com.dstresdf

import java.io.File
import java.lang.Thread.sleep
import java.util.concurrent.atomic.AtomicBoolean

fun main() {

    val stopRequested = AtomicBoolean(false)
    val mainThread = Thread.currentThread()

    Runtime.getRuntime().addShutdownHook(Thread {
        stopRequested.set(true)
        mainThread.join(5000)
    })
    println("Generating speech...")

    val speech = VoiceStudio.generate("Привет! Задача выполнена. Проверка голоса. ")
    val speechFile = File("/private/tmp/likeaboss-kotlin.wav")
    speechFile.writeBytes(speech)

    println("Speech saved: ${speechFile.absolutePath}")
    val phoneFile = File("/private/tmp/likeaboss-kotlin-phone.wav")

    val exitCode = ProcessBuilder(
        "/opt/homebrew/bin/ffmpeg",
        "-y",
        "-i", speechFile.absolutePath,
        "-ac", "1",
        "-ar", "8000",
        "-c:a", "pcm_s16le",
        phoneFile.absolutePath
    )
        .inheritIO()
        .start()
        .waitFor()

    check(exitCode == 0) {
        "FFmpeg conversion failed"
    }

    val samples = Audio.readWav(phoneFile)

    val client = SipClient(
        "192.168.50.1", 5062,
        "192.168.50.2", 5060
    )

    try {
        client.startCall()
        println("INVITE sent")
        var stopDeadline = 0L
        while (true) {
            if (stopRequested.get()) {
                if (stopDeadline == 0L) {
                    stopDeadline = System.nanoTime() + 3_000_000_000L
                    println("Stopping application")
                }

                if (client.isConnected()) {
                    client.endCall()
                } else {
                    client.cancelCall()
                }

                if (client.isCallEnded() || System.nanoTime() >= stopDeadline) {
                    break
                }
            }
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
    } finally {
        client.close()
    }

}
