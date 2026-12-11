package com.personal.erpcollector

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object WebhookSender {
    data class SendResult(
        val shouldRemoveFromQueue: Boolean,
        val statusLabel: String,
        val detail: String
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun send(url: String, payload: JSONObject): SendResult {
        if (url.isBlank() || !url.startsWith("https://")) {
            return SendResult(false, "설정오류", "웹 앱 URL이 올바르지 않습니다.")
        }

        val body = payload.toString().toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url(url)
            .post(body)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val respText = response.body?.string().orEmpty().trim()
                if (!response.isSuccessful) {
                    return SendResult(
                        shouldRemoveFromQueue = false,
                        statusLabel = "HTTP ${response.code}",
                        detail = respText.take(120)
                    )
                }

                // Parse JSON returned by Apps Script doPost
                try {
                    val json = JSONObject(respText)
                    val status = json.optString("status", "unknown")
                    val message = json.optString("message", "")
                    when (status) {
                        "ok" -> SendResult(true, "전송성공", "시트 기록 완료")
                        "duplicate" -> SendResult(true, "중복제외", "이미 기록된 알림")
                        "ignored" -> SendResult(true, "비거래무시", "거래 외 알림 필터링")
                        "error" -> {
                            val isAuthErr = message.contains("Unauthorized", ignoreCase = true)
                            SendResult(
                                shouldRemoveFromQueue = false,
                                statusLabel = if (isAuthErr) "비밀키오류" else "서버오류",
                                detail = message.ifBlank { respText.take(120) }
                            )
                        }
                        else -> SendResult(true, "응답($status)", respText.take(100))
                    }
                } catch (_: Exception) {
                    // Sometimes Google returns HTML if deployment access is not set to Anyone
                    if (respText.contains("accounts.google.com", ignoreCase = true) ||
                        respText.contains("<!DOCTYPE html", ignoreCase = true)
                    ) {
                        SendResult(
                            shouldRemoveFromQueue = false,
                            statusLabel = "배포권한오류",
                            detail = "Apps Script 액세스 권한을 '모든 사용자'로 설정하세요."
                        )
                    } else {
                        SendResult(true, "전송완료", respText.take(100))
                    }
                }
            }
        } catch (e: Exception) {
            SendResult(
                shouldRemoveFromQueue = false,
                statusLabel = "통신대기",
                detail = e.message ?: "네트워크 오류"
            )
        }
    }
}
