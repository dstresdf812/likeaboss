package com.dstresdf

import java.net.InetSocketAddress

object Sdp {
    fun createOffer(
        localIp: String,
        rtpPort: Int,
        sessionId: Long
    ) : String {
        val lines = listOf(
            "v=0",
            "o=mac $sessionId 1 IN IP4 $localIp",
            "s=-",
            "c=IN IP4 $localIp",
            "t=0 0",
            "m=audio $rtpPort RTP/AVP 0",
            "a=rtpmap:0 PCMU/8000",
            "a=sendonly"
        )

        return lines.joinToString(separator = "\r\n", postfix = "\r\n")
    }

    fun parseAnswer(text: String): InetSocketAddress {
        val lines = text.split("\r\n")
        val cLine = lines.find { it.startsWith("c=IN IP4 ") }
            ?: throw IllegalArgumentException("Missing c line in SDP answer")
        val mLine = lines.find { it.startsWith("m=audio ") }
            ?: throw IllegalArgumentException("Missing m line in SDP answer")

        val ip = cLine.removePrefix("c=IN IP4 ").trim()
        val mParts = mLine.trim().split(Regex("[ \\t]+"))
        require(mParts.size >= 4) { "Invalid audio line" }
        require(mParts[2] == "RTP/AVP") { "Unsupported RTP transport" }
        require("0" in mParts.drop(3)) { "PCMU is not supported" }
        val port = mParts[1].toIntOrNull()
            ?: throw IllegalArgumentException("Invalid port in m line of SDP answer")
        require(port in 1..65535) { "Audio stream is disabled or port is invalid" }
        return InetSocketAddress(ip, port)
    }
}