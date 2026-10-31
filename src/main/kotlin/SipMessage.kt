package com.dstresdf

import java.nio.ByteBuffer

data class SipMessage(
    val startLine: String,
    val headers: List<Pair<String, String>>,
    val body: String = ""
) {

    fun toByteArray(): ByteArray {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)

        val headerText = buildString {
            append(startLine).append("\r\n")

            for ((name, value) in headers) {
                if (name.equals("Content-Length", true) ||
                    name.equals("l", true)
                ) continue

                append("$name: $value\r\n")
            }

            append("Content-Length: ${bodyBytes.size}\r\n")
            append("\r\n")
        }
        return headerText.toByteArray(Charsets.UTF_8) + bodyBytes
    }

    companion object {
        fun toSipMessage(arr: ByteArray): SipMessage {
            val headerEnd = (0 until arr.size - 3).firstOrNull { i ->
                arr[i] == 13.toByte() &&
                        arr[i + 1] == 10.toByte() &&
                        arr[i + 2] == 13.toByte() &&
                        arr[i + 3] == 10.toByte()
            } ?: throw IllegalArgumentException("Missing SIP header separator")

            val headerText = arr.copyOfRange(0, headerEnd)
                .toString(Charsets.UTF_8)

            val lines = headerText.split("\r\n")
            val startLine = lines.first()

            require(startLine.isNotBlank()) { "Empty SIP start line" }

            val headers = mutableListOf<Pair<String, String>>()

            for (line in lines.drop(1)) {
                if (line.startsWith(' ') || line.startsWith('\t')) {
                    require(headers.isNotEmpty()) {
                        "Invalid folded SIP header"
                    }

                    val previous = headers.removeAt(headers.lastIndex)
                    headers.add(
                        previous.first to
                                (previous.second + " " + line.trimStart())
                    )
                    continue
                }

                val delimInd = line.indexOf(':')
                require(delimInd > 0) { "Invalid SIP header: $line" }

                val name = line.substring(0, delimInd).trim()
                val value = line.substring(delimInd + 1).trim()

                headers.add(name to value)
            }

            val lengthHeaders = headers.filter {
                it.first.equals("Content-Length", ignoreCase = true) ||
                        it.first.equals("l", ignoreCase = true)
            }

            require(lengthHeaders.size <= 1) {
                "Duplicate Content-Length"
            }

            val contentLength = lengthHeaders.firstOrNull()
                ?.second
                ?.toIntOrNull()

            if (lengthHeaders.isNotEmpty()) {
                require(contentLength != null && contentLength >= 0) {
                    "Invalid Content-Length"
                }
            }

            val bodyStart = headerEnd + 4
            val availableBytes = arr.size - bodyStart
            val bodyLength = contentLength ?: availableBytes

            require(bodyLength <= availableBytes) {
                "SIP body is shorter than Content-Length"
            }

            val body = arr.copyOfRange(
                bodyStart,
                bodyStart + bodyLength
            ).toString(Charsets.UTF_8)

            return SipMessage(startLine, headers, body)
        }
    }
}
