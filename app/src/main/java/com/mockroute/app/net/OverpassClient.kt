package com.mockroute.app.net

import android.content.Context
import android.util.Log
import com.mockroute.core.streets.Overpass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class OverpassException(val userMessage: String, cause: Throwable? = null) : Exception(userMessage, cause)

/**
 * Overpass with a 30-day disk cache (save time stored in a side file, never File.lastModified()), descriptive
 * User-Agent, backoff on 429/504 (2 s, 6 s), a second public endpoint on network failure, and a hard cap of
 * [DAILY_LIMIT] network queries per day (counted by the caller via [onRequest]).
 */
class OverpassClient(context: Context) {
    private val dir = File(context.cacheDir, "overpass").apply { mkdirs() }

    /** Cached body for [query] if younger than 30 days. */
    suspend fun cached(query: String): Pair<String, Long>? = withContext(Dispatchers.IO) {
        val key = Overpass.cacheKey(query)
        val body = File(dir, "$key.json")
        val meta = File(dir, "$key.meta")
        if (!body.exists() || !meta.exists()) return@withContext null
        val savedAt = meta.readText().trim().toLongOrNull() ?: return@withContext null
        if (System.currentTimeMillis() - savedAt > TTL_MS) {
            body.delete()
            meta.delete()
            return@withContext null
        }
        val text = body.readText()
        // Versions before 1.0.2 could keep an answer in which the server gave up half-way.
        if (Overpass.problem(text) != null) {
            body.delete()
            meta.delete()
            return@withContext null
        }
        text to savedAt
    }

    /** Network fetch (no cache read); stores the result in the cache. */
    suspend fun fetch(query: String, requestsToday: Int, onRequest: suspend () -> Unit): String {
        if (requestsToday >= DAILY_LIMIT) {
            throw OverpassException("That's enough street downloads for today ($DAILY_LIMIT). Areas you already used still work.")
        }
        var lastError: OverpassException? = null
        for (endpoint in Overpass.ENDPOINTS) {
            for (backoff in listOf(0L, 2_000L, 6_000L)) {
                if (backoff > 0) delay(backoff)
                onRequest()
                try {
                    val (code, body) = post(endpoint, query)
                    when {
                        // The server gave up half-way (its answer still says 200): never keep that as "the streets".
                        code in 200..299 && body != null && Overpass.problem(body) != null -> {
                            lastError = OverpassException("The street server couldn't finish. Try a smaller area, or try again later.")
                            break // try the next endpoint
                        }
                        code in 200..299 && body != null -> {
                            store(query, body)
                            return body
                        }
                        code == 429 || code == 504 -> lastError = OverpassException("The street server is busy. Wait a minute and try again.")
                        code == 400 -> throw OverpassException("The street server doesn't understand this shape. Try a simpler one.")
                        else -> {
                            lastError = OverpassException("The street server doesn't work right now (error $code).")
                            break // try the next endpoint
                        }
                    }
                } catch (e: IOException) {
                    Log.w(TAG, "Overpass $endpoint failed", e)
                    lastError = OverpassException("Can't download the streets: check the internet connection.", e)
                    break // next endpoint
                }
            }
        }
        throw lastError ?: OverpassException("The street server doesn't work right now.")
    }

    private suspend fun post(endpoint: String, query: String): Pair<Int, String?> = withContext(Dispatchers.IO) {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
            setRequestProperty("User-Agent", Overpass.USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        try {
            conn.outputStream.use { it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            code to stream?.bufferedReader()?.use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun store(query: String, body: String) = withContext(Dispatchers.IO) {
        runCatching {
            val key = Overpass.cacheKey(query)
            File(dir, "$key.json").writeText(body)
            File(dir, "$key.meta").writeText(System.currentTimeMillis().toString())
        }
    }

    companion object {
        private const val TAG = "OverpassClient"
        const val DAILY_LIMIT = 100
        private const val TTL_MS = 30L * 24 * 3600 * 1000
    }
}
