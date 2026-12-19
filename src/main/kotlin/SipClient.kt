package com.dstresdf

import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.Selector
import java.nio.channels.SelectionKey
import java.util.UUID

class SipClient(
        private val localHost: String,
        private val localPort: Int,
        private val remoteHost: String,
        private val remotePort: Int,
        private val timerClock: () -> Long = System::nanoTime,
) {
    private val selector = Selector.open()
    private val channel = DatagramChannel.open().apply {
        bind(InetSocketAddress(localHost, localPort))
        configureBlocking(false)
        register(selector, SelectionKey.OP_READ)
    }

    private var currentInvite: SipMessage? = null
    private var currentAck: SipMessage? = null
    private var currentBye: SipMessage? = null
    private var currentCancel: SipMessage? = null

    private var callProgressReceived = false
    private var cancelConfirmed = false
    private var rtpAddress: InetSocketAddress? = null
    private var audioThread: Thread? = null

    private var inviteStartedAt = 0L
    private var nextInviteRetryAt = 0L
    private var inviteRetryInterval = 500_000_000L
    private var ringingStartedAt = 0L
    private var requestStartedAt = 0L
    private var nextRequestRetryAt = 0L
    private var requestRetryInterval = 500_000_000L

    enum class CallState {
        IDLE, CALLING, CONNECTED, ENDING, ENDED
    }

    private var state = CallState.IDLE

    fun sendMessage(message: SipMessage) {
        val data = message.toByteArray()

        val remoteAddress = java.net.InetSocketAddress(remoteHost, remotePort)
        channel.send(java.nio.ByteBuffer.wrap(data), remoteAddress)
    }

    fun createInvite(): SipMessage {
        val sessionId = kotlin.random.Random.nextLong(1, Long.MAX_VALUE)
        val sdp = Sdp.createOffer(localHost, 4000, sessionId)

        val startLine = "INVITE sip:$remoteHost SIP/2.0"
        val headers = listOf(
            "Via" to "SIP/2.0/UDP $localHost:$localPort;branch=z9hG4bK${UUID.randomUUID()}",
            "Max-Forwards" to "70",
            "From" to "<sip:mac@$localHost>;tag=${UUID.randomUUID()}",
            "To" to "<sip:$remoteHost>",
            "Call-ID" to "${UUID.randomUUID()}@$localHost",
            "CSeq" to "1 INVITE",
            "Contact" to "<sip:mac@$localHost:$localPort>",
            "Content-Type" to "application/sdp",
        )

        return SipMessage(startLine, headers, sdp)
    }


    fun createCancel(invite: SipMessage): SipMessage {
        fun header(name: String): String =
            invite.headers.first { it.first.equals(name, true) }.second

        val uri = invite.startLine.split(" ")[1]
        val cseq = header("CSeq").substringBefore(" ")

        val headers = listOf(
            "Via" to header("Via"),
            "Max-Forwards" to "70",
            "From" to header("From"),
            "To" to header("To"),
            "Call-ID" to header("Call-ID"),
            "CSeq" to "$cseq CANCEL"
        )

        return SipMessage("CANCEL $uri SIP/2.0", headers)
    }

    fun startCall() {
        check(currentInvite == null)

        val invite = createInvite()
        currentInvite = invite
        sendMessage(invite)
        inviteStartedAt = timerClock()
        nextInviteRetryAt = inviteStartedAt + inviteRetryInterval
        state = CallState.CALLING
    }

    fun handleCallProgress(response: SipMessage): Boolean {
        if (state != CallState.CALLING) {
            return false
        }

        fun header(message: SipMessage, name: String): String =
            message.headers.first { it.first.equals(name, true) }.second

        val invite = checkNotNull(currentInvite)
        if (header(invite, "Call-ID") != header(response, "Call-ID")) {
            println("Ignoring call progress from another call")
            return false
        }

        val inviteCseq = header(invite, "CSeq").trim().split(Regex("[ \\t]+"))
        val responseCseq = header(response, "CSeq").trim().split(Regex("[ \\t]+"))
        if (inviteCseq != responseCseq) {
            println("Ignoring call progress with different CSeq")
            return false
        }

        if (response.startLine.startsWith("SIP/2.0 180 ") && ringingStartedAt == 0L) {
            ringingStartedAt = timerClock()
        }

        callProgressReceived = true
        return true
    }

    fun cancelCall() {
        if (state != CallState.CALLING ||
            !callProgressReceived ||
            currentCancel != null
        ) {
            return
        }

        val invite = checkNotNull(currentInvite)
        val cancel = createCancel(invite)
        currentCancel = cancel
        sendMessage(cancel)
        startRequestTimer()
        println("CANCEL sent")
    }

    fun receiveResponse(timeoutMs: Long) : SipMessage? {
        val start = System.nanoTime()
        while (true) {
            val elapsed = System.nanoTime() - start
            val remaining = timeoutMs - elapsed / 1_000_000
            if (remaining <= 0) {
                return null
            }
            val ready = selector.select(remaining)
            if (ready > 0) {
                val iterator = selector.selectedKeys().iterator()

                while (iterator.hasNext()) {
                    val key = iterator.next()
                    iterator.remove()

                    if (!key.isValid || !key.isReadable) continue
                    val buffer = ByteBuffer.allocate(65535)
                    val sender = channel.receive(buffer) ?: continue
                    if (sender != InetSocketAddress(remoteHost, remotePort)) {
                        continue
                    }
                    buffer.flip()
                    val arr = ByteArray(buffer.remaining())
                    buffer.get(arr)
                    val message = SipMessage.toSipMessage(arr);
                    return message
                }
            }
        }

    }

    fun confirmCall(response: SipMessage) : Boolean {
        fun header(message: SipMessage, name: String): String =
            message.headers.first { it.first.equals(name, true) }.second

        val invite = checkNotNull(currentInvite)
        if (header(invite, "Call-ID") != header(response, "Call-ID")) {
            println("Ignoring INVITE response from another call")
            return false;
        }
        val inviteCseq = header(invite, "CSeq").trim().split(Regex("[ \\t]+"))
        val responseCseq = header(response, "CSeq").trim().split(Regex("[ \\t]+"))
        if (inviteCseq != responseCseq) {
            println("Ignoring INVITE response with different CSeq")
            return false
        }

        if (currentAck == null) currentAck = createAckFor2xx(invite, response)
        sendMessage(checkNotNull(currentAck))
        if (state == CallState.CALLING) {
            rtpAddress = Sdp.parseAnswer(response.body)
            println("RTP destination: $rtpAddress")
            state = CallState.CONNECTED
            return true
        }
        return false
    }

    fun handleInviteFailure(response: SipMessage) : Boolean {
        fun header(message: SipMessage, name: String): String =
            message.headers.first { it.first.equals(name, true) }.second

        val invite = checkNotNull(currentInvite)
        if (header(invite, "Call-ID") != header(response, "Call-ID")) {
            println("Ignoring INVITE failure from another call")
            return false
        }
        val inviteCseq = header(invite, "CSeq").trim().split(Regex("[ \\t]+"))
        val responseCseq = header(response, "CSeq").trim().split(Regex("[ \\t]+"))
        if (inviteCseq != responseCseq) {
            println("Ignoring INVITE failure with different CSeq")
            return false
        }

        val ack = createAckForNon2xx(invite, response)
        sendMessage(ack)
        state = CallState.ENDED
        return true
    }

    fun confirmBye(response: SipMessage) : Boolean {
        fun header(message: SipMessage, name: String): String =
            message.headers.first { it.first.equals(name, true) }.second

        val bye = currentBye ?: return false
        if (header(bye, "Call-ID") != header(response, "Call-ID")) {
            println("Ignoring BYE response from another call")
            return false
        }
        val byeCseq = header(bye, "CSeq").trim().split(Regex("[ \\t]+"))
        val responseCseq = header(response, "CSeq").trim().split(Regex("[ \\t]+"))
        if (byeCseq != responseCseq) {
            println("Ignoring BYE response with different CSeq")
            return false
        }

        state = CallState.ENDED
        return true
    }

    fun confirmCancel(response: SipMessage): Boolean {
        fun header(message: SipMessage, name: String): String? =
            message.headers.firstOrNull { it.first.equals(name, true) }?.second

        val cancel = currentCancel ?: return false

        if (header(cancel, "Call-ID") != header(response, "Call-ID")) {
            return false
        }

        val cancelCseq = header(cancel, "CSeq")?.trim()?.split(Regex("[ \\t]+"))
        val responseCseq = header(response, "CSeq")?.trim()?.split(Regex("[ \\t]+"))

        if (cancelCseq != responseCseq) {
            return false
        }

        cancelConfirmed = true
        return true
    }

    fun endCall() {
        check(state == CallState.CONNECTED) {
            "Call is not connected"
        }
        audioThread?.interrupt()
        val bye = createBye(checkNotNull(currentAck))
        currentBye = bye
        sendMessage(bye)
        startRequestTimer()
        state = CallState.ENDING
    }

    fun processTimers() {
        val now = timerClock()

        if (state == CallState.ENDING) {
            processRequestTimer(checkNotNull(currentBye), now)
            return
        }

        if (state != CallState.CALLING) {
            return
        }

        if (currentCancel != null) {
            if (!cancelConfirmed) {
                processRequestTimer(checkNotNull(currentCancel), now)
            } else if (now - requestStartedAt >= 32_000_000_000L) {
                println("Waiting for INVITE final response timeout")
                state = CallState.ENDED
            }
            return
        }

        if (callProgressReceived) {
            if (ringingStartedAt == 0L && now - inviteStartedAt >= 60_000_000_000L && currentCancel == null) {
                println("Call progress timeout")
                cancelCall()
                return
            }
            if (ringingStartedAt != 0L && now - ringingStartedAt >= 60_000_000_000L && currentCancel == null) {
                println("Ringing timeout")
                cancelCall()
            }
            return
        }

        if (now - inviteStartedAt >= 32_000_000_000L) {
            println("INVITE timeout")
            state = CallState.ENDED
            return
        }

        if (now >= nextInviteRetryAt) {
            val invite = checkNotNull(currentInvite)
            sendMessage(invite)

            println("INVITE resent")

            inviteRetryInterval *= 2
            nextInviteRetryAt = now + inviteRetryInterval
        }
    }

    private fun startRequestTimer() {
        requestStartedAt = timerClock()
        requestRetryInterval = 500_000_000L
        nextRequestRetryAt = requestStartedAt + requestRetryInterval
    }

    private fun processRequestTimer(request: SipMessage, now: Long) {
        if (now - requestStartedAt >= 32_000_000_000L) {
            println("Request timeout")
            state = CallState.ENDED
            return
        }

        if (now >= nextRequestRetryAt) {
            sendMessage(request)
            println("${request.startLine} resent")

            requestRetryInterval = minOf(
                requestRetryInterval * 2,
                4_000_000_000L
            )

            nextRequestRetryAt = now + requestRetryInterval
        }
    }

    fun replyToBye(request: SipMessage) {
        val requestCallId = request.headers.first {
            it.first.equals("Call-ID", true)
        }.second

        val inviteCallId = checkNotNull(currentInvite).headers.first {
            it.first.equals("Call-ID", true)
        }.second

        val sameCall = requestCallId == inviteCallId
        println("BYE Call-ID: $requestCallId; current: $inviteCallId")

        val startLine = if (sameCall) {
            "SIP/2.0 200 OK"
        } else {
            "SIP/2.0 481 Call/Transaction Does Not Exist"
        }
        val names = listOf("Via", "From", "To", "Call-ID", "CSeq")
        val headers = request.headers.filter { header ->
            names.any { it.equals(header.first, true) }
        }
        val response = SipMessage(startLine, headers)
        sendMessage(response)
        if (sameCall) {
            audioThread?.interrupt()
            state = CallState.ENDED
            println("Call ended")
        }
    }

    private fun createBye(ack: SipMessage): SipMessage {
        val cseq = ack.headers.first { it.first.equals("CSeq", true) }
            .second.substringBefore(' ').toLong() + 1
        val headers = ack.headers.map { (name, value) ->
            when {
                name.equals("Via", true) ->
                    name to "${value.substringBefore(';')};branch=z9hG4bK${UUID.randomUUID()}"
                name.equals("CSeq", true) -> name to "$cseq BYE"
                else -> name to value
            }
        }
        return SipMessage(ack.startLine.replaceFirst("ACK ", "BYE "), headers)
    }

    private fun createAckForNon2xx(invite: SipMessage, response: SipMessage): SipMessage {
        fun header(message: SipMessage, name: String): String =
            message.headers.first { it.first.equals(name, true) }.second

        val uri = invite.startLine.split(' ')[1]
        val cseq = header(invite, "CSeq").substringBefore(' ')
        val headers = listOf(
            "Via" to header(invite, "Via"),
            "Max-Forwards" to "70",
            "From" to header(invite, "From"),
            "To" to header(response, "To"),
            "Call-ID" to header(invite, "Call-ID"),
            "CSeq" to "$cseq ACK"
        ) + invite.headers.filter { it.first.equals("Route", true) }

        return SipMessage("ACK $uri SIP/2.0", headers)
    }

    private fun createAckFor2xx(invite: SipMessage, response: SipMessage): SipMessage {
        fun header(message: SipMessage, name: String): String =
            message.headers.first { it.first.equals(name, true) }.second

        require(response.headers.none { it.first.equals("Record-Route", true) }) {
            "Record-Route пока не поддерживается"
        }

        val contact = header(response, "Contact")
        require('<' in contact && '>' in contact) {
            "Ожидается Contact в формате <sip:...>"
        }
        val uri = contact.substringAfter('<').substringBefore('>')
        val via = header(invite, "Via").substringBefore(';')
        val cseq = header(invite, "CSeq").substringBefore(' ')

        val headers = listOf(
            "Via" to "$via;branch=z9hG4bK${UUID.randomUUID()}",
            "Max-Forwards" to "70",
            "From" to header(invite, "From"),
            "To" to header(response, "To"),
            "Call-ID" to header(invite, "Call-ID"),
            "CSeq" to "$cseq ACK"
        )

        return SipMessage("ACK $uri SIP/2.0", headers)
    }

    fun playAudio(samples: ShortArray, statsEnabled: Boolean, stressEnabled: Boolean, allocate: Boolean) {
        if (state != CallState.CONNECTED || audioThread != null) {
            return
        }
        val address = checkNotNull(rtpAddress)
        audioThread = kotlin.concurrent.thread() {
            try {
                RtpSender.send(samples, localHost, address, statsEnabled, stressEnabled, allocate)
            } catch (_: InterruptedException) {
                println("Audio stopped")
            } catch (e: Exception) {
                if (!Thread.currentThread().isInterrupted) {
                    e.printStackTrace()
                }
            }
        }
    }

    fun isAudioFinished(): Boolean =
        state == CallState.CONNECTED && audioThread?.isAlive == false

    fun isConnected(): Boolean =
        state == CallState.CONNECTED

    fun isCallEnded(): Boolean =
        state == CallState.ENDED

    fun close() {
        audioThread?.interrupt()
        audioThread?.join()
        channel.close()
        selector.close()
    }
}