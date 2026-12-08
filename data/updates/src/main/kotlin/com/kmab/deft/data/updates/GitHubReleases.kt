package com.kmab.deft.data.updates

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal interface ReleaseSource {
    /** The newest published release with an APK for one of [abis], or null when there is none. */
    suspend fun latest(abis: List<String>): Release?

    /** Saves [asset] to [target], reporting the bytes received so far. A failed download leaves no file. */
    suspend fun download(
        asset: ReleaseAsset,
        target: File,
        onProgress: (Long) -> Unit,
    )
}

private const val LATEST_RELEASE = "https://api.github.com/repos/kmab5/deft/releases/latest"
private const val HTTP_RATE_LIMITED = 429
private const val CONNECT_TIMEOUT_SECONDS = 20L
private const val READ_TIMEOUT_SECONDS = 30L
private const val CHECK_TIMEOUT_SECONDS = 20L
private const val MAX_JSON_BYTES = 2L * 1024 * 1024
private const val MAX_REDIRECTS = 5
private const val BUFFER_BYTES = 64 * 1024
private const val PROGRESS_STEP_BYTES = 256L * 1024

@Singleton
internal class GitHubReleases(
    context: Context,
    private val endpoint: HttpUrl,
    private val trusted: (HttpUrl) -> Boolean,
) : ReleaseSource {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) :
        this(context, LATEST_RELEASE.toHttpUrl(), ::isTrustedDownloadUrl)

    private val userAgent = updatesUserAgent(context.packageManager.getPackageInfo(context.packageName, 0).versionName)

    // Redirects are followed by hand so every hop is checked before it is contacted.
    private val client =
        OkHttpClient
            .Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

    override suspend fun latest(abis: List<String>): Release? {
        val request =
            Request
                .Builder()
                .url(endpoint)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", userAgent)
                .build()
        return send(request, CHECK_TIMEOUT_SECONDS, UpdateError.OFFLINE, ::readRelease)?.let { parseRelease(it, abis) }
    }

    override suspend fun download(
        asset: ReleaseAsset,
        target: File,
        onProgress: (Long) -> Unit,
    ) {
        var next = asset.url.toHttpUrlOrNull()
        if (next == null || asset.size !in 1..MAX_APK_BYTES) throw UpdateException(UpdateError.UNTRUSTED)
        var hops = 0
        while (next != null) {
            if (!trusted(next) || hops++ > MAX_REDIRECTS) throw UpdateException(UpdateError.UNTRUSTED)
            val request =
                Request
                    .Builder()
                    .url(next)
                    .header("User-Agent", userAgent)
                    .build()
            next =
                send(request, 0, UpdateError.DOWNLOAD) { response ->
                    redirectOrSave(response, asset, target, onProgress)
                }
        }
    }

    /** Runs [read] on OkHttp's thread, so it may only fail with an [IOException]. */
    private suspend fun <T> send(
        request: Request,
        timeoutSeconds: Long,
        failure: UpdateError,
        read: (Response) -> T,
    ): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            call.timeout().timeout(timeoutSeconds, TimeUnit.SECONDS)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        continuation.resumeWithException(UpdateException(UpdateError.OFFLINE, e))
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        try {
                            continuation.resume(response.use(read))
                        } catch (e: IOException) {
                            continuation.resumeWithException(e as? UpdateException ?: UpdateException(failure, e))
                        }
                    }
                },
            )
        }
}

/** Names the installed Deft version to GitHub, so the header follows every release. */
internal fun updatesUserAgent(versionName: String?): String =
    "Deft/${versionName?.takeIf(String::isNotBlank) ?: "unknown"} (https://github.com/kmab5/deft)"

internal fun httpFailure(code: Int): UpdateError =
    when (code) {
        HttpURLConnection.HTTP_FORBIDDEN, HTTP_RATE_LIMITED -> UpdateError.RATE_LIMITED
        else -> UpdateError.SERVER
    }

/** A project without a published release answers 404, which is not an error. */
private fun readRelease(response: Response): String? {
    if (response.code == HttpURLConnection.HTTP_NOT_FOUND) return null
    if (!response.isSuccessful) throw UpdateException(httpFailure(response.code))
    val source = response.body?.source()
    if (source == null || source.request(MAX_JSON_BYTES + 1)) throw UpdateException(UpdateError.UNREADABLE)
    return source.readUtf8()
}

private fun redirectOrSave(
    response: Response,
    asset: ReleaseAsset,
    target: File,
    onProgress: (Long) -> Unit,
): HttpUrl? {
    if (response.isRedirect) {
        return response.header("Location")?.let(response.request.url::resolve)
            ?: throw UpdateException(UpdateError.DOWNLOAD)
    }
    if (!response.isSuccessful) throw UpdateException(httpFailure(response.code))
    save(response, asset, target, onProgress)
    return null
}

private fun save(
    response: Response,
    asset: ReleaseAsset,
    target: File,
    onProgress: (Long) -> Unit,
) {
    val body = response.body
    val declared = body?.contentLength() ?: -1L
    if (body == null || (declared != -1L && declared != asset.size)) throw UpdateException(UpdateError.UNTRUSTED)
    try {
        target.outputStream().use { output -> copy(body.byteStream(), output, asset.size, onProgress) }
    } catch (e: IOException) {
        target.delete()
        throw e
    }
}

/** Copies exactly [size] bytes. A longer or shorter body is not the published asset. */
private fun copy(
    input: InputStream,
    output: OutputStream,
    size: Long,
    onProgress: (Long) -> Unit,
) {
    val buffer = ByteArray(BUFFER_BYTES)
    var received = 0L
    var reported = 0L
    var read = input.read(buffer)
    while (read != -1) {
        received += read
        if (received > size) throw UpdateException(UpdateError.UNTRUSTED)
        output.write(buffer, 0, read)
        if (received - reported >= PROGRESS_STEP_BYTES || received == size) {
            reported = received
            onProgress(received)
        }
        read = input.read(buffer)
    }
    if (received != size) throw UpdateException(UpdateError.DOWNLOAD)
}
