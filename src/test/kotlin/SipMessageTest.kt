
package com.dstresdf

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals

class SipMessageTest {

    @Test
    fun testSipMessage() {
        val message = SipMessage(
            startLine = "SIP/2.0 200 OK",
            headers = listOf("Call-ID" to "test123"),
            body = "Привет"
        )
        val byteArray = message.toByteArray()
        val parsedMessage = SipMessage.toSipMessage(byteArray)

        assertEquals(message.startLine, parsedMessage.startLine)
        assertEquals(message.body, parsedMessage.body)

        val callId = parsedMessage.headers.find {
            it.first.equals("Call-ID", ignoreCase = true)
        }?.second

        assertEquals("test123", callId)

        val contentLength = parsedMessage.headers.find {
            it.first.equals("Content-Length", ignoreCase = true)
        }?.second

        assertEquals("12", contentLength)
    }
}
