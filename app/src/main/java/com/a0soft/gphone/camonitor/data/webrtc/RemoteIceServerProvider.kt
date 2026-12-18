package com.a0soft.gphone.camonitor.data.webrtc

import android.content.Context
import com.a0soft.gphone.camonitor.config.AppConfig
import com.a0soft.gphone.camonitor.log.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.PeerConnection
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/**
 * Retrieves short-lived TURN ICE configuration from the Matrix backend.
 * The Metered Secret Key never leaves the backend. Only expiring TURN
 * credentials are delivered to this app, as required by WebRTC.
 */
internal class RemoteIceServerProvider(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("matrix_turn_cache", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val tag = "RemoteIceServerProvider"

    fun readCached(): List<PeerConnection.IceServer>? {
        val expiresAt = prefs.getLong(KEY_EXPIRY, 0L)
        if (expiresAt <= System.currentTimeMillis() + 60_000L) return null
        val raw = prefs.getString(KEY_SERVERS, null) ?: return null
        return runCatching { parseIceServers(JSONArray(raw)) }.getOrNull()
    }

    suspend fun refresh(force: Boolean = false): List<PeerConnection.IceServer>? = withContext(Dispatchers.IO) {
        val endpoint = AppConfig.TURN_CREDENTIAL_URL.trim()
        if (endpoint.isEmpty()) return@withContext null
        mutex.withLock {
            if (!force) {
                val lastFetch = prefs.getLong(KEY_FETCHED_AT, 0L)
                if (System.currentTimeMillis() - lastFetch < REFRESH_INTERVAL_MS) {
                    return@withLock readCached()
                }
            }
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $CLIENT_TOKEN")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val status = connection.responseCode
                if (status != HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException("TURN config endpoint returned HTTP $status")
                }
                val payload = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val response = JSONObject(payload)
                val servers = response.optJSONArray("iceServers")
                    ?: throw IllegalStateException("TURN response has no iceServers array")
                val parsed = parseIceServers(servers)
                if (parsed.none { server -> server.urls.any { it.startsWith("turn:", true) || it.startsWith("turns:", true) } }) {
                    throw IllegalStateException("TURN response contains no relay server")
                }
                val expiry = runCatching {
                    Instant.parse(response.getString("expiresAt")).toEpochMilli()
                }.getOrDefault(System.currentTimeMillis() + DEFAULT_CACHE_MS)
                prefs.edit()
                    .putString(KEY_SERVERS, servers.toString())
                    .putLong(KEY_EXPIRY, expiry)
                    .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
                    .apply()
                AppLogger.i(tag, "Fetched runtime TURN configuration (account=${response.optString("account", "unknown")}, servers=${parsed.size})")
                parsed
            } catch (error: Exception) {
                AppLogger.w(tag, "Runtime TURN refresh failed; keeping cached/static ICE servers: ${error.message}")
                readCached()
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun parseIceServers(array: JSONArray): List<PeerConnection.IceServer> {
        val result = ArrayList<PeerConnection.IceServer>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val urls = ArrayList<String>()
            when (val raw = item.opt("urls")) {
                is String -> urls.add(raw)
                is JSONArray -> for (i in 0 until raw.length()) raw.optString(i).takeIf { it.isNotBlank() }?.let(urls::add)
            }
            if (urls.isEmpty()) continue
            val username = item.optString("username").takeIf { it.isNotBlank() && it != "null" }
            val credential = item.optString("credential").takeIf { it.isNotBlank() && it != "null" }
            val builder = PeerConnection.IceServer.builder(urls)
            username?.let(builder::setUsername)
            credential?.let(builder::setPassword)
            result.add(builder.createIceServer())
        }
        return result
    }

    private companion object {
        const val KEY_SERVERS = "ice_servers_json"
        const val KEY_EXPIRY = "expires_at"
        const val KEY_FETCHED_AT = "fetched_at"
        const val CLIENT_TOKEN = "matrix-android-v1"
        const val REFRESH_INTERVAL_MS = 10 * 60 * 1000L
        const val DEFAULT_CACHE_MS = 6 * 60 * 60 * 1000L
    }
}
