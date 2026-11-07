
package com.dstresdf

fun main() {
    val client = SipClient(
        "192.168.50.1", 5062,
        "192.168.50.2", 5060
    )

    client.startCall()
    println("INVITE sent")

    val start = System.currentTimeMillis()

    while (System.currentTimeMillis() - start < 10_000) {
        val response = client.receiveResponse(500) ?: continue

        println("Received: ${response.startLine}")
        if (response.startLine.startsWith("BYE ")) {
            client.replyToBye(response)
            println("Call ended")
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
            client.confirmBye(response)
            println("Call ended")
            continue
        }

        if (cseq.endsWith("INVITE", ignoreCase = true)) {
            when (code) {
                in 100..199 -> {
                    client.handleCallProgress()
                    println("Call in progress")
                }

                in 200..299 -> {
                    println("Call accepted!")
                    client.confirmCall(response)
                    println("SDP телефона:\n${response.body}")
                }

                in 300..699 -> {
                    client.handleInviteFailure(response)
                    println("Call failed: $code")
                    continue
                }
            }
        }
    }

    println("Done")
}
