package com.dstresdf

import java.io.File
import java.lang.Thread.sleep
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

fun main(args: Array<String>) {
    val stopRequested = AtomicBoolean(false)
    val mainThread = Thread.currentThread()
    val statsEnabled = "--stats" in args
    val stressEnabled = "--stress" in args
    val allocate = "--allocate" in args
    Runtime.getRuntime().addShutdownHook(Thread {
        stopRequested.set(true)
        mainThread.join(5000)
    })

    if (args.firstOrNull() == "agent") {
        val messages = LinkedBlockingQueue<String>()
        startAgentServer(messages)

        while (!stopRequested.get()) {
            val text = messages.poll(500, TimeUnit.MILLISECONDS)
                ?: continue

            try {
                notifyByPhone(text, stopRequested, statsEnabled, stressEnabled, allocate)
            } catch (e: Exception) {
                System.err.println("Notification failed: ${e.message}")
            }
        }

        return
    }

    if (args.firstOrNull() == "music") {
        val path = args.getOrNull(1)
        if (path == null) {
            println("Specify audio file: music <path>")
            return
        }

        val audioFile = File(path)
        if (!audioFile.isFile) {
            println("Audio file not found: $path")
            return
        }

        playByPhone(audioFile, stopRequested, statsEnabled,stressEnabled, allocate)
        return
    }

    println("Usage: agent [--stats] [--stress] [--allocate] | music <audio-file> [--stats] [--stress] [--allocate]")
}

fun notifyByPhone(text: String, stopRequested: AtomicBoolean, statsEnabled: Boolean, stressEnabled: Boolean, allocate: Boolean) {
    println("Generating speech...")

    val speech = VoiceStudio.generate(text)
    val speechFile = File("/private/tmp/likeaboss-kotlin.wav")
    speechFile.writeBytes(speech)

    println("Speech saved: ${speechFile.absolutePath}")
    playByPhone(speechFile, stopRequested, statsEnabled, stressEnabled, allocate)
}

fun playByPhone(audioFile: File, stopRequested: AtomicBoolean, statsEnabled: Boolean, stressEnabled: Boolean, allocate: Boolean) {
    val phoneFile = File("/private/tmp/likeaboss-kotlin-phone.wav")
    val exitCode = ProcessBuilder(
        "/opt/homebrew/bin/ffmpeg",
        "-y",
        "-i", audioFile.absolutePath,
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
    if (stopRequested.get()) {
        return
    }
    val client = SipClient(
        "192.168.50.1", 5062,
        "192.168.50.2", 5060
    )

    try {
        client.startCall()
        println("INVITE sent")
        var stopDeadline = 0L
        while (true) {
            client.processTimers()
            if (client.isCallEnded()) {
                break
            }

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
            val response = client.receiveResponse(50) ?: continue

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

            if (cseq.endsWith(" CANCEL") && code in 200..299) {
                if (client.confirmCancel(response)) {
                    println("CANCEL confirmed")
                }
                continue
            }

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
                            client.playAudio(samples, statsEnabled, stressEnabled, allocate)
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