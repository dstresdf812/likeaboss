package com.dstresdf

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
}