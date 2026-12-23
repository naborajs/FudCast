package com.apoorvdarshan.calorietracker.services.telemetry

import android.content.Context
import com.apoorvdarshan.calorietracker.models.UnitRegion
import com.apoorvdarshan.calorietracker.services.SecureHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class AdminAnnouncement(
    val id: String,
    val title: String,
    val body: String,
    val actionLabel: String? = null,
    val actionUrl: String? = null
)

/**
 * Privacy-first anonymous telemetry & future admin-announcement client backed by the
 * isolated `fudcast` schema on Nishant's self-hosted VPS Supabase (`https://api.naborajs.me`).
 *
 * Strictly zero personal data: sends ONLY a random local install UUID, app version,
 * platform ("android"), and optional 2-letter region code — at most once per 24 hours.
 * Disabled gracefully when no public anon key is configured in this open-source build.
 */
class AppTelemetryService(
    private val context: Context,
    private val baseUrl: String = DEFAULT_SUPABASE_URL,
    private val anonKey: String = ""
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val client: OkHttpClient by lazy {
        SecureHttpClient.builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    val isEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true) && anonKey.isNotBlank() && baseUrl.startsWith("https://")

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun installId(): String {
        val existing = prefs.getString(KEY_INSTALL_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL_ID, created).apply()
        return created
    }

    /** Sends an anonymous heartbeat at most once every 24 hours (no PII). */
    suspend fun sendDailyHeartbeatIfDue(appVersion: String): Boolean = withContext(Dispatchers.IO) {
        if (!isEnabled) return@withContext false
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_HEARTBEAT_MS, 0L)
        if (now - last < HEARTBEAT_INTERVAL_MS) return@withContext false

        val country = runCatching { UnitRegion.country(context).uppercase().takeIf { it.length == 2 } }.getOrNull()
        val payload = JSONObject().apply {
            put("p_install_id", installId())
            put("p_app_version", appVersion.take(40))
            put("p_platform", "android")
            if (country != null) put("p_country_code", country)
        }
        val request = Request.Builder()
            .url("$baseUrl/rest/v1/rpc/record_heartbeat")
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $anonKey")
            .header("Content-Profile", SCHEMA)
            .header("Accept-Profile", SCHEMA)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        runCatching {
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    prefs.edit().putLong(KEY_LAST_HEARTBEAT_MS, now).apply()
                    true
                } else {
                    false
                }
            }
        }.getOrDefault(false)
    }

    /** Fetches the newest active admin broadcast notice (returns null if unconfigured or offline). */
    suspend fun fetchLatestAnnouncement(): AdminAnnouncement? = withContext(Dispatchers.IO) {
        if (!isEnabled) return@withContext null
        val dismissed = prefs.getStringSet(KEY_DISMISSED_IDS, emptySet()).orEmpty()
        val request = Request.Builder()
            .url("$baseUrl/rest/v1/announcements?select=id,title,body,action_label,action_url&active=eq.true&order=created_at.desc&limit=5")
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $anonKey")
            .header("Accept-Profile", SCHEMA)
            .get()
            .build()

        runCatching {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val arr = JSONArray(resp.body.string())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    if (id.isEmpty() || id in dismissed) continue
                    val url = obj.optString("action_url").takeIf { it.startsWith("https://") }
                    return@withContext AdminAnnouncement(
                        id = id,
                        title = obj.optString("title"),
                        body = obj.optString("body"),
                        actionLabel = obj.optString("action_label").takeIf { it.isNotBlank() },
                        actionUrl = url
                    )
                }
                null
            }
        }.getOrNull()
    }

    fun dismissAnnouncement(id: String) {
        val current = prefs.getStringSet(KEY_DISMISSED_IDS, emptySet()).orEmpty().toMutableSet()
        current.add(id)
        prefs.edit().putStringSet(KEY_DISMISSED_IDS, current).apply()
    }

    companion object {
        const val DEFAULT_SUPABASE_URL = "https://api.naborajs.me"
        const val SCHEMA = "fudcast"
        private const val PREFS_NAME = "fudcast_telemetry"
        private const val KEY_ENABLED = "telemetry_enabled"
        private const val KEY_INSTALL_ID = "install_uuid"
        private const val KEY_LAST_HEARTBEAT_MS = "last_heartbeat_ms"
        private const val KEY_DISMISSED_IDS = "dismissed_announcement_ids"
        private const val HEARTBEAT_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }
}
