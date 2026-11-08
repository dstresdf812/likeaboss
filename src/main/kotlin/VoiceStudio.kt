package com.dstresdf

import java.net.http.HttpClient
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpRequest
import java.net.http.HttpResponse

object VoiceStudio {
    private val client = HttpClient.newHttpClient()

    fun generate(text: String): ByteArray {
        val body = "text=${URLEncoder.encode(text, Charsets.UTF_8)}" +
                "&profile_id=b20aa19b" +
                "&language=Russian" +
                "&wav_bits=32" +
                "&num_step=64" +
                "&postprocess_output=false" +
                "&effect_preset=raw"

        val request = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:3900/generate"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()

        val response = client.send(
            request,
            HttpResponse.BodyHandlers.ofByteArray()
        )

        check(response.statusCode() == 200) {
            "VoiceStudio returned HTTP ${response.statusCode()}"
        }

        return response.body()
    }
}