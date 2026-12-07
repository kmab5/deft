package com.kmab.deft.data.matching

import android.content.Context
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal interface EditionProvider {
    suspend fun search(lookup: Lookup): SearchResult

    suspend fun isbns(numbers: List<String>): SearchResult

    suspend fun cover(id: Long): ByteArray
}

internal class ProviderPause(
    message: String,
) : IOException(message)

private const val HTTP_RATE_LIMITED = 429
private const val CACHE_BYTES = 20L * 1024 * 1024
private const val REQUEST_TIMEOUT_SECONDS = 20L
private const val MAX_JSON_BYTES = 1024 * 1024
private const val MAX_COVER_BYTES = 5 * 1024 * 1024
private const val REQUEST_INTERVAL_MS = 1000L

@Singleton
internal class OpenLibrary(
    context: Context,
    private val endpoint: HttpUrl,
) : EditionProvider {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) :
        this(context, "https://openlibrary.org/search/editions.json".toHttpUrl())

    private val userAgent = deftUserAgent(context.packageManager.getPackageInfo(context.packageName, 0).versionName)
    private val client =
        OkHttpClient
            .Builder()
            .cache(Cache(File(context.cacheDir, "openlibrary"), CACHE_BYTES))
            .callTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (response.isSuccessful) {
                    response.newBuilder().header("Cache-Control", "private, max-age=604800").build()
                } else {
                    response
                }
            }.build()
    private val gate = Mutex()
    private var lastRequest = 0L

    override suspend fun search(lookup: Lookup): SearchResult {
        val isbn = lookup.isbn
        if (isbn != null) return isbns(listOf(isbn))
        val title = quoted(lookup.title)
        val words =
            lookup.author
                .orEmpty()
                .split(Regex("\\s+"))
                .filter(String::isNotBlank)
        val author = words.joinToString(" AND ") { quoted(it) }
        val query = if (author.isEmpty()) "title:$title" else "title:$title AND author_name:($author)"
        return query(searchUrl().addQueryParameter("q", query))
    }

    private fun quoted(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    override suspend fun isbns(numbers: List<String>): SearchResult {
        require(numbers.isNotEmpty() && numbers.all { it.matches(Regex("[0-9X]{10,13}")) })
        return query(searchUrl().addQueryParameter("q", numbers.joinToString(" OR ") { "isbn:" + it }))
    }

    private fun searchUrl() =
        endpoint
            .newBuilder()
            .addQueryParameter("limit", "12")
            .addQueryParameter(
                "fields",
                "key,work_key,title,author_name,isbn,cover_i,publish_date",
            )

    private suspend fun query(url: HttpUrl.Builder): SearchResult =
        withContext(Dispatchers.Default) {
            val text = fetch(url.build(), MAX_JSON_BYTES).decodeToString()
            try {
                parseSearch(text)
            } catch (e: org.json.JSONException) {
                throw IOException("Open Library returned an unreadable response", e)
            } catch (e: IllegalArgumentException) {
                throw IOException("Open Library returned an invalid edition", e)
            }
        }

    override suspend fun cover(id: Long): ByteArray {
        require(id > 0)
        return fetch("https://covers.openlibrary.org/b/id/$id-L.jpg?default=false".toHttpUrl(), MAX_COVER_BYTES)
    }

    private suspend fun fetch(
        url: HttpUrl,
        limit: Int,
    ): ByteArray =
        gate.withLock {
            delay((REQUEST_INTERVAL_MS - (SystemClock.elapsedRealtime() - lastRequest)).coerceAtLeast(0))
            lastRequest = SystemClock.elapsedRealtime()
            val request =
                Request
                    .Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .build()
            suspendCancellableCoroutine { continuation ->
                val call = client.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(
                    object : Callback {
                        override fun onFailure(
                            call: Call,
                            e: IOException,
                        ) {
                            continuation.resumeWithException(e)
                        }

                        override fun onResponse(
                            call: Call,
                            response: Response,
                        ) {
                            try {
                                response.use {
                                    if (!it.isSuccessful) throw httpFailure(it.code)
                                    val source =
                                        it.body?.source() ?: throw IOException("Empty Open Library response")
                                    if (source.request(
                                            limit.toLong() + 1,
                                        )
                                    ) {
                                        throw IOException("Open Library response too large")
                                    }
                                    continuation.resume(source.readByteArray())
                                }
                            } catch (e: IOException) {
                                continuation.resumeWithException(e)
                            }
                        }
                    },
                )
            }
        }
}

/** Names the installed Deft version to Open Library, so the header follows every release. */
internal fun deftUserAgent(versionName: String?): String =
    "Deft/${versionName?.takeIf(String::isNotBlank) ?: "unknown"} (https://github.com/kmab5/deft)"

internal fun httpFailure(code: Int): IOException =
    when (code) {
        java.net.HttpURLConnection.HTTP_UNAUTHORIZED, java.net.HttpURLConnection.HTTP_FORBIDDEN ->
            ProviderPause("Open Library denied access. Lookup paused.")
        java.net.HttpURLConnection.HTTP_BAD_GATEWAY,
        java.net.HttpURLConnection.HTTP_UNAVAILABLE,
        java.net.HttpURLConnection.HTTP_GATEWAY_TIMEOUT,
        ->
            ProviderPause("Open Library is temporarily unavailable (HTTP $code). Resume later.")
        HTTP_RATE_LIMITED -> ProviderPause("Open Library has temporarily limited requests. Resume later.")
        else -> IOException("Open Library returned HTTP $code")
    }
