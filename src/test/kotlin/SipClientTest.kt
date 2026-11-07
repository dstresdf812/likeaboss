package com.dstresdf

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SipClientTest {
    private val invite = SipMessage(
        "INVITE sip:192.168.50.2 SIP/2.0",
        listOf(
            "Via" to "SIP/2.0/UDP 192.168.50.1:5062;branch=z9hG4bKoriginal;rport",
            "From" to "<sip:mac@192.168.50.1>;tag=local123",
            "To" to "<sip:192.168.50.2>",
            "Call-ID" to "call123@192.168.50.1",
            "CSeq" to "1 INVITE"
        )
    )

    private val response = SipMessage(
        "SIP/2.0 200 OK",
        listOf(
            "From" to "<sip:mac@192.168.50.1>;tag=local123",
            "To" to "<sip:192.168.50.2>;tag=phone123",
            "Call-ID" to "call123@192.168.50.1",
            "CSeq" to "1 INVITE",
            "Contact" to "\"Office phone\" <sip:phone@192.168.50.2:5070;transport=udp>;expires=60"
        ),
        "SDP answer must not be copied into ACK"
    )

    private fun header(message: SipMessage, name: String): String =
        message.headers.first { it.first.equals(name, true) }.second

    @Test
    fun createsAckUsingContactAndDialogHeaders() {
        val ack = SipClient.createAckFor2xx(invite, response)

        assertEquals("ACK sip:phone@192.168.50.2:5070;transport=udp SIP/2.0", ack.startLine)
        assertEquals(header(invite, "From"), header(ack, "From"))
        assertEquals(header(response, "To"), header(ack, "To"))
        assertEquals(header(invite, "Call-ID"), header(ack, "Call-ID"))
        assertEquals("1 ACK", header(ack, "CSeq"))
        assertEquals("70", header(ack, "Max-Forwards"))
        val via = header(ack, "Via")
        assertTrue(via.startsWith("SIP/2.0/UDP 192.168.50.1:5062;branch=z9hG4bK"))
        assertNotEquals("z9hG4bKoriginal", via.substringAfter("branch="))
        assertFalse("rport" in via)
        assertEquals("", ack.body)

        val parsed = SipMessage.toSipMessage(ack.toByteArray())
        assertEquals("0", header(parsed, "Content-Length"))
        assertEquals("", parsed.body)
    }

    @Test
    fun rejectsUnsupportedRouteSet() {
        val routed = response.copy(headers = response.headers +
                ("Record-Route" to "<sip:proxy@192.168.50.3;lr>"))

        assertThrows(IllegalArgumentException::class.java) {
            SipClient.createAckFor2xx(invite, routed)
        }
    }
}
