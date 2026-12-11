package com.personal.erpcollector

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PrefsManager {
    private const val PREF_NAME = "erp_collector_prefs"

    const val ACTION_LOGS_UPDATED = "com.personal.erpcollector.LOGS_UPDATED"

    private const val KEY_URL = "webhook_url"
    private const val KEY_SECRET = "secret_key"
    private const val KEY_HYUNDAI = "enabled_hyundai"
    private const val KEY_KAKAOBANK = "enabled_kakaobank"
    private const val KEY_SHINHAN = "enabled_shinhan"
    private const val KEY_KB = "enabled_kb"
    private const val KEY_CUSTOM_PKGS = "custom_packages"
    private const val KEY_QUEUE = "pending_queue"
    private const val KEY_LOGS = "recent_logs"

    private const val DEFAULT_URL =
        "https://script.google.com/macros/s/AKfycbyQMohest7SnrBpljlY2HRAObkHDBVgTJlRt9rCEa_146MAATUQ4yTTJ6UzoU_NOPQ44w/exec"

    private val lock = Any()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getWebhookUrl(context: Context): String =
        prefs(context).getString(KEY_URL, DEFAULT_URL)?.trim().orEmpty().ifBlank { DEFAULT_URL }

    fun getSecretKey(context: Context): String =
        prefs(context).getString(KEY_SECRET, "")?.trim().orEmpty()

    fun isHyundaiEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_HYUNDAI, true)
    fun isKakaoBankEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_KAKAOBANK, true)
    fun isShinhanEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SHINHAN, false)
    fun isKbEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_KB, false)
    fun getCustomPackages(context: Context): String =
        prefs(context).getString(KEY_CUSTOM_PKGS, "")?.trim().orEmpty()

    fun saveSettings(
        context: Context,
        url: String,
        secret: String,
        hyundai: Boolean,
        kakaoBank: Boolean,
        shinhan: Boolean,
        kb: Boolean,
        customPackages: String
    ) {
        prefs(context).edit()
            .putString(KEY_URL, url.trim())
            .putString(KEY_SECRET, secret.trim())
            .putBoolean(KEY_HYUNDAI, hyundai)
            .putBoolean(KEY_KAKAOBANK, kakaoBank)
            .putBoolean(KEY_SHINHAN, shinhan)
            .putBoolean(KEY_KB, kb)
            .putString(KEY_CUSTOM_PKGS, customPackages.trim())
            .apply()
    }

    fun isTargetPackage(context: Context, pkg: String): Boolean {
        val lower = pkg.lowercase(Locale.ROOT)

        if (isHyundaiEnabled(context) &&
            (lower == "com.hyundaicard.appcard" || lower.contains("hyundaicard"))
        ) return true

        if (isKakaoBankEnabled(context) &&
            (lower == "com.kakaobank.channel" || lower.contains("kakaobank"))
        ) return true

        if (isShinhanEnabled(context) &&
            (lower == "com.shcard.smartpay" || lower == "com.shinhan.sbanking" ||
                lower.contains("shcard") || lower.contains("shinhan"))
        ) return true

        if (isKbEnabled(context) &&
            (lower == "com.kbcard.cxh.appcard" || lower == "com.kbstar.kbbank" ||
                lower.contains("kbcard") || lower.contains("kbstar"))
        ) return true

        val custom = getCustomPackages(context)
        if (custom.isNotBlank()) {
            val tokens = custom.split(",").map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }
            if (tokens.any { lower == it || lower.contains(it) }) return true
        }

        return false
    }

    fun enqueuePayload(context: Context, payload: JSONObject) {
        synchronized(lock) {
            val arr = readQueueLocked(context)
            arr.put(payload)
            // Keep max 100 queued items
            val trimmed = JSONArray()
            val start = maxOf(0, arr.length() - 100)
            for (i in start until arr.length()) {
                trimmed.put(arr.get(i))
            }
            prefs(context).edit().putString(KEY_QUEUE, trimmed.toString()).apply()
        }
        notifyUi(context)
    }

    fun getPendingQueue(context: Context): List<JSONObject> {
        synchronized(lock) {
            val arr = readQueueLocked(context)
            val list = mutableListOf<JSONObject>()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { list.add(it) }
            }
            return list
        }
    }

    fun replacePendingQueue(context: Context, remaining: List<JSONObject>) {
        synchronized(lock) {
            val arr = JSONArray()
            remaining.forEach { arr.put(it) }
            prefs(context).edit().putString(KEY_QUEUE, arr.toString()).apply()
        }
        notifyUi(context)
    }

    fun getPendingCount(context: Context): Int {
        synchronized(lock) {
            return readQueueLocked(context).length()
        }
    }

    private fun readQueueLocked(context: Context): JSONArray {
        val raw = prefs(context).getString(KEY_QUEUE, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    fun appendLog(context: Context, status: String, pkg: String, summary: String) {
        synchronized(lock) {
            val time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.KOREA).format(Date())
            val shortPkg = pkg.substringAfterLast('.')
            val line = "[$time] $status | $shortPkg | $summary"

            val raw = prefs(context).getString(KEY_LOGS, "[]") ?: "[]"
            val arr = try {
                JSONArray(raw)
            } catch (_: Exception) {
                JSONArray()
            }

            val updated = JSONArray()
            updated.put(line)
            val limit = minOf(arr.length(), 29)
            for (i in 0 until limit) {
                updated.put(arr.getString(i))
            }
            prefs(context).edit().putString(KEY_LOGS, updated.toString()).apply()
        }
        notifyUi(context)
    }

    fun getLogsText(context: Context): String {
        synchronized(lock) {
            val raw = prefs(context).getString(KEY_LOGS, "[]") ?: "[]"
            val arr = try {
                JSONArray(raw)
            } catch (_: Exception) {
                JSONArray()
            }
            if (arr.length() == 0) return "아직 수신된 알림이 없습니다."
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                if (i > 0) sb.append("\n")
                sb.append(arr.getString(i))
            }
            return sb.toString()
        }
    }

    fun clearLogs(context: Context) {
        synchronized(lock) {
            prefs(context).edit().putString(KEY_LOGS, "[]").apply()
        }
        notifyUi(context)
    }

    private fun notifyUi(context: Context) {
        val intent = Intent(ACTION_LOGS_UPDATED).setPackage(context.packageName)
        context.applicationContext.sendBroadcast(intent)
    }
}
