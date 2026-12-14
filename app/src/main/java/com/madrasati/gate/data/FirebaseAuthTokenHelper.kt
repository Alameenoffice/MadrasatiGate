package com.madrasati.gate.data

import android.content.Context
import android.os.SystemClock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object FirebaseAuthTokenHelper {
    private const val API_KEY = "AIzaSyD0cqrHd0A4q1VPnzjQoN7IP6Qnf4aNtG0"
    private const val PREFS = "madrasati_gate_auth"
    private const val KEY_RT = "anon_refresh_token"
    private val tokenLock = Any()
    @Volatile private var appCtx: Context? = null
    @Volatile private var cachedIdToken: String? = null
    @Volatile private var cachedRefreshToken: String? = null
    @Volatile private var tokenExpiresAtElapsedMs: Long = 0L

    fun init(ctx: Context) { synchronized(tokenLock) { appCtx = ctx.applicationContext; if (cachedRefreshToken.isNullOrBlank()) cachedRefreshToken = appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString(KEY_RT, null)?.trim()?.takeIf { it.isNotEmpty() } } }

    fun getIdToken(forceRefresh: Boolean = false): String? {
        val now = SystemClock.elapsedRealtime()
        val existing = cachedIdToken
        if (!forceRefresh && !existing.isNullOrBlank() && now < tokenExpiresAtElapsedMs - 120_000L) {
            return existing
        }
        synchronized(tokenLock) {
            val nowLocked = SystemClock.elapsedRealtime()
            val existingLocked = cachedIdToken
            if (!forceRefresh && !existingLocked.isNullOrBlank() && nowLocked < tokenExpiresAtElapsedMs - 120_000L) {
                return existingLocked
            }
            val apiKey = API_KEY.trim()
            if (apiKey.isEmpty()) return null

            val refreshed = cachedRefreshToken?.takeIf { it.isNotBlank() }?.let { rt ->
                refreshWithToken(apiKey, rt)
            }
            if (!refreshed.isNullOrBlank()) return refreshed

            return signInAnonymously(apiKey)
        }
    }

    fun openAuthenticatedConnection(rawUrl: URL): HttpURLConnection {
        val urlStr = rawUrl.toString()
        val host = rawUrl.host.orEmpty().lowercase()
        val isRtdb = host.endsWith("firebaseio.com") || host.endsWith("firebasedatabase.app")
        val isFirestore = host == "firestore.googleapis.com"

        if (!isRtdb && !isFirestore) {
            return rawUrl.openConnection() as HttpURLConnection
        }

        val token = runCatching { getIdToken() }.getOrNull()
        if (token.isNullOrBlank()) {
            return rawUrl.openConnection() as HttpURLConnection
        }

        return if (isRtdb) {
            val finalUrl = if (urlStr.contains("auth=")) {
                urlStr
            } else {
                val sep = if (urlStr.contains("?")) "&" else "?"
                "$urlStr${sep}auth=$token"
            }
            URL(finalUrl).openConnection() as HttpURLConnection
        } else {
            (rawUrl.openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", "Bearer $token")
            }
        }
    }

    private fun signInAnonymously(apiKey: String): String? = runCatching {
        val conn = (URL("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$apiKey")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            conn.outputStream.use { it.write("""{"returnSecureToken":true}""".toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@runCatching null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val idToken = json.optString("idToken", "").trim()
            val refreshToken = json.optString("refreshToken", "").trim()
            val expiresInSec = json.optString("expiresIn", "3600").toLongOrNull() ?: 3600L
            if (idToken.isNotEmpty()) {
                cachedIdToken = idToken
                if (refreshToken.isNotEmpty()) { cachedRefreshToken = refreshToken; appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(KEY_RT, refreshToken)?.apply() }
                tokenExpiresAtElapsedMs = SystemClock.elapsedRealtime() + expiresInSec * 1000L
                idToken
            } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun refreshWithToken(apiKey: String, refreshToken: String): String? = runCatching {
        val conn = (URL("https://securetoken.googleapis.com/v1/token?key=$apiKey")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        try {
            val payload = "grant_type=refresh_token&refresh_token=${URLEncoder.encode(refreshToken, "UTF-8")}"
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) {
                if (conn.responseCode == 400) { cachedRefreshToken = null; appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.remove(KEY_RT)?.apply() }
                return@runCatching null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val idToken = json.optString("id_token", "").trim()
            val newRefresh = json.optString("refresh_token", "").trim()
            val expiresInSec = json.optString("expires_in", "3600").toLongOrNull() ?: 3600L
            if (idToken.isNotEmpty()) {
                cachedIdToken = idToken
                if (newRefresh.isNotEmpty()) { cachedRefreshToken = newRefresh; appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(KEY_RT, newRefresh)?.apply() }
                tokenExpiresAtElapsedMs = SystemClock.elapsedRealtime() + expiresInSec * 1000L
                idToken
            } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
