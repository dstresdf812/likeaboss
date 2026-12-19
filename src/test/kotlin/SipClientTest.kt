package com.dstresdf

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import kotlin.test.*

class SipClientTest {
    private val host = "127.0.0.1"
    private val phone = DatagramSocket(0, InetAddress.getByName(host))
    private var nowMs = 1000L
    private val client = SipClient(host, 0, host, phone.localPort) { nowMs * 1_000_000 }

    @AfterEach
    fun close() {
        phone.close()
        client.close()
    }

    private fun advance(ms: Long) {
        nowMs += ms
        client.processTimers()
    }

    private fun receive(method: String): SipMessage {
        phone.soTimeout = 1000
        val packet = DatagramPacket(ByteArray(4096), 4096)
        phone.receive(packet)
        val message = SipMessage.toSipMessage(packet.data.copyOf(packet.length))
        assertEquals(method, message.startLine.substringBefore(' '))
        return message
    }

    private fun expectSilence() {
        phone.soTimeout = 40
        assertFailsWith<SocketTimeoutException> {
            phone.receive(DatagramPacket(ByteArray(4096), 4096))
        }
    }

    private fun invite(): SipMessage {
        client.startCall()
        return receive("INVITE")
    }

    private fun response(request: SipMessage, status: String, body: String = "") =
        SipMessage("SIP/2.0 $status", request.headers.map { (name, value) ->
            name to when (name) {
                "To" -> value.substringBefore(';') + ";tag=phone"
                "Contact" -> "<sip:phone@$host>"
                else -> value
            }
        }, body)

    @Test
    fun retransmitsSameInviteUntilTimeout() {
        val original = invite()
        advance(499)
        expectSilence()
        for (delay in listOf(1L, 1000L, 2000L, 4000L, 8000L, 16000L)) {
            advance(delay)
            assertEquals(original, receive("INVITE"))
        }
        advance(499)
        assertFalse(client.isCallEnded())
        advance(1)
        assertTrue(client.isCallEnded())
        expectSilence()
    }

    @Test
    fun ignoresProgressFromAnotherCall() {
        val request = invite()
        val foreign = response(request, "180 Ringing").copy(headers = listOf("Call-ID" to "other"))
        assertFalse(client.handleCallProgress(foreign))
        advance(500)
        assertEquals(request, receive("INVITE"))
    }

    @Test
    fun tryingWithoutRingingTimesOutFromOriginalInvite() {
        val request = invite()
        advance(200)
        assertTrue(client.handleCallProgress(response(request, "100 Trying")))
        advance(59_799)
        expectSilence()
        advance(1)
        receive("CANCEL")
        advance(32_000)
        assertTrue(client.isCallEnded())
    }

    @Test
    fun duplicateRingingDoesNotResetDeadlineAndCancelWaitsForFinalResponse() {
        val request = invite()
        val ringing = response(request, "180 Ringing")
        advance(300)
        assertTrue(client.handleCallProgress(ringing))
        advance(59_999)
        expectSilence()
        assertTrue(client.handleCallProgress(ringing))
        advance(1)
        val cancel = receive("CANCEL")
        advance(500)
        assertEquals(cancel, receive("CANCEL"))
        assertFalse(client.confirmCancel(response(request, "200 OK")))
        assertTrue(client.confirmCancel(response(cancel, "200 OK")))
        advance(1000)
        expectSilence()
        assertFalse(client.isCallEnded())
        assertTrue(client.handleInviteFailure(response(request, "487 Request Terminated")))
        receive("ACK")
        assertTrue(client.isCallEnded())
    }

    private fun connect(): SipMessage {
        val ok = response(invite(), "200 OK", "c=IN IP4 $host\r\nm=audio 5000 RTP/AVP 0\r\n")
        assertTrue(client.confirmCall(ok))
        receive("ACK")
        assertTrue(client.isConnected())
        return ok
    }

    @Test
    fun duplicateSuccessResendsAckWithoutConnectingTwice() {
        val ok = connect()
        assertFalse(client.confirmCall(ok))
        receive("ACK")
        assertTrue(client.isConnected())
    }

    @Test
    fun byeRetriesAreCappedAtFourSecondsAndStopOnConfirmation() {
        val ok = connect()
        client.endCall()
        val bye = receive("BYE")
        assertFalse(client.confirmBye(ok))
        for (delay in listOf(500L, 1000L, 2000L, 4000L, 4000L)) {
            advance(delay)
            assertEquals(bye, receive("BYE"))
        }
        assertTrue(client.confirmBye(response(bye, "200 OK")))
        advance(4000)
        expectSilence()
        assertTrue(client.isCallEnded())
    }
}
