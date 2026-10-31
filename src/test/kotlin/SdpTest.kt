package com.dstresdf

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertTrue

class SdpTest {

    @Test
    fun testCreateOffer() {
        val sdp = Sdp.createOffer(
            localIp = "192.168.50.1",
            rtpPort = 4000,
            sessionId = 12345L
        )
        assertTrue("c=IN IP4 192.168.50.1" in sdp)
        assertTrue("m=audio 4000 RTP/AVP 0" in sdp)
        assertTrue("a=rtpmap:0 PCMU/8000" in sdp)
        assertTrue(sdp.endsWith("\r\n"))
        assertTrue(!sdp.replace("\r\n", "").contains("\n"))
    }
}