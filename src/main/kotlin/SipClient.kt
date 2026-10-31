package com.dstresdf

import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.util.UUID

class SipClient(
        private val localHost: String,
        private val localPort: Int,
        private val remoteHost: String,
        private val remotePort: Int,
) {
    private val channel = DatagramChannel.open().bind(
        java.net.InetSocketAddress(localHost, localPort)
    );

    private var currentInvite: SipMessage? = null

    fun sendMessage(message: SipMessage) {
        val data = message.toByteArray()

        val remoteAddress = java.net.InetSocketAddress(remoteHost, remotePort)
        channel.send(java.nio.ByteBuffer.wrap(data), remoteAddress)
    }

    fun receiveMessage() : ByteArray {
        val buffer = ByteBuffer.allocate(4096);
        channel.receive(buffer)
        buffer.flip()
        val arr = ByteArray(buffer.remaining())
        buffer.get(arr)
        return arr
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


}