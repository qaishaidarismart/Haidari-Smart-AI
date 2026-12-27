package com.qhsmart.haidari

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object AiClient {
    fun ask(endpoint: String, model: String, apiKey: String, prompt: String): String {
        require(endpoint.startsWith("https://", ignoreCase = true)) {
            "آدرس سرور باید با HTTPS آغاز شود."
        }
        require(model.isNotBlank()) { "نام مدل را در تنظیمات وارد کنید." }
        require(apiKey.isNotBlank()) { "کلید API وارد نشده است." }

        val base = endpoint.trimEnd('/')
        val url = URL(if (base.endsWith("/chat/completions")) base else "$base/chat/completions")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }

        try {
            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put(
                    "content",
                    "شما دستیار هوشمند مؤدب و دقیق هستید. به زبان دری افغانستان، روشن و محترمانه پاسخ دهید."
                ))
                .put(JSONObject().put("role", "user").put("content", prompt))
            val body = JSONObject().put("model", model).put("messages", messages).toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("سرور پاسخ مناسب نداد (HTTP $code). تنظیمات را بررسی کنید.")
            }
            val json = JSONObject(response)
            return json.getJSONArray("choices")
                .getJSONObject(0).getJSONObject("message").getString("content").trim()
        } finally {
            connection.disconnect()
        }
    }
}
