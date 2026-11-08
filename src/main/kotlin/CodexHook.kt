package com.dstresdf

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object CodexHook {
    fun readText(input: String): String {
        val event = Json.parseToJsonElement(input).jsonObject

        return event["last_assistant_message"]
            ?.jsonPrimitive
            ?.contentOrNull
            ?: ""
    }
}