package com.kmab.deft.data.updates

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Answers each request on a local socket, so no test reaches the network. */
private class LocalServer(
    private val answer: (String) -> String,
) {
    private val listener = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    val requests = CopyOnWriteArrayList<List<String>>()
    val origin = "http://127.0.0.1:${listener.localPort}"

    init {
        thread(isDaemon = true) {
            try {
                while (true) serve()
            } catch (_: SocketException) {
                // The test closed the listener.
            }
        }
    }

    private fun serve() {
        listener.accept().use { socket ->
            val input = socket.getInputStream().bufferedReader()
            val head = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
            requests += head
            socket.getOutputStream().use { it.write(answer(head.first().split(" ")[1]).toByteArray()) }
        }
    }

    fun close() = listener.close()
}

private fun ok(
    body: String,
    length: Int = body.length,
) = "HTTP/1.1 200 OK\r\nContent-Length: $length\r\nConnection: close\r\n\r\n$body"

private fun status(
    line: String,
    headers: String = "",
) = "HTTP/1.1 $line\r\n${headers}Content-Length: 0\r\nConnection: close\r\n\r\n"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubReleasesTest {
    @get:Rule val temp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var server: LocalServer? = null

    @After fun stop() {
        server?.close()
    }

    private fun source(
        trusted: (HttpUrl) -> Boolean = { it.host == "127.0.0.1" },
        answer: (String) -> String,
    ): Pair<GitHubReleases, LocalServer> {
        val started = LocalServer(answer).also { server = it }
        val endpoint = "${started.origin}/repos/kmab5/deft/releases/latest".toHttpUrl()
        return GitHubReleases(context, endpoint, trusted) to started
    }

    private fun failure(block: suspend () -> Unit): UpdateError? =
        runCatching { runBlocking { block() } }.exceptionOrNull()?.let { (it as UpdateException).error }

    @Test fun userAgentNamesTheInstalledVersionAndTheProjectUrl() {
        assertEquals("Deft/1.1.0 (https://github.com/kmab5/deft)", updatesUserAgent("1.1.0"))
        assertEquals("Deft/unknown (https://github.com/kmab5/deft)", updatesUserAgent(" "))
    }

    @Test fun latestAsksGitHubForJsonAndReadsTheRelease() =
        runBlocking {
            shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).versionName = "1.1.0"
            val url = "https://github.com/kmab5/deft/releases/download/v1.2.0-1/deft-1.2.0.apk"
            val asset = """{"name":"deft-1.2.0.apk","size":42,"browser_download_url":"$url"}"""
            val (source, server) = source { ok("""{"tag_name":"v1.2.0-1","body":"Notes","assets":[$asset]}""") }
            val release = source.latest(listOf("arm64-v8a"))
            val expected = ReleaseAsset("deft-1.2.0.apk", url, 42, null)
            assertEquals(Release(ReleaseVersion("1.2.0", 1_020_001), "Notes", expected), release)
            val request = server.requests.single()
            assertEquals("GET /repos/kmab5/deft/releases/latest HTTP/1.1", request.first())
            assertTrue(request.contains("Accept: application/vnd.github+json"))
            assertTrue(request.contains("User-Agent: Deft/1.1.0 (https://github.com/kmab5/deft)"))
        }

    @Test fun aProjectWithoutReleasesHasNoUpdate() =
        runBlocking {
            val (source, _) = source { status("404 Not Found") }
            assertNull(source.latest(emptyList()))
        }

    @Test fun checkFailuresAreToldApart() {
        val answers =
            mapOf(
                status("403 Forbidden") to UpdateError.RATE_LIMITED,
                status("429 Too Many Requests") to UpdateError.RATE_LIMITED,
                status("503 Service Unavailable") to UpdateError.SERVER,
                status("302 Found", "Location: /elsewhere\r\n") to UpdateError.SERVER,
                ok("<html>") to UpdateError.UNREADABLE,
            )
        answers.forEach { (answer, expected) ->
            assertEquals(answer, expected, failure { source { answer }.first.latest(emptyList()) })
        }
        val (offline, server) = source { ok("{}") }
        server.close()
        assertEquals(UpdateError.OFFLINE, failure { offline.latest(emptyList()) })
    }

    @Test fun downloadFollowsTrustedRedirectsAndReportsProgress() =
        runBlocking {
            val body = "x".repeat(300_000)
            val (source, server) =
                source { path -> if (path == "/asset") status("302 Found", "Location: /stored\r\n") else ok(body) }
            val target = File(temp.root, "deft.apk")
            val progress = mutableListOf<Long>()
            val asset = ReleaseAsset("deft.apk", "${server.origin}/asset", body.length.toLong(), null)
            source.download(asset, target) { progress += it }
            assertEquals(body, target.readText())
            assertEquals(body.length.toLong(), progress.last())
            assertEquals(progress.sorted(), progress)
            assertEquals(listOf("GET /asset HTTP/1.1", "GET /stored HTTP/1.1"), server.requests.map { it.first() })
        }

    @Test fun aBodyThatDisagreesWithTheReleaseLeavesNoFile() {
        val target = File(temp.root, "deft.apk")
        val declared = source { ok("abc") }
        val wrongLength = ReleaseAsset("deft.apk", "${declared.second.origin}/asset", 5, null)
        assertEquals(UpdateError.UNTRUSTED, failure { declared.first.download(wrongLength, target) {} })
        val short = source { ok("abc", length = 5) }
        val cutOff = ReleaseAsset("deft.apk", "${short.second.origin}/asset", 5, null)
        assertEquals(UpdateError.DOWNLOAD, failure { short.first.download(cutOff, target) {} })
        val missing = source { status("404 Not Found") }
        val gone = ReleaseAsset("deft.apk", "${missing.second.origin}/asset", 5, null)
        assertEquals(UpdateError.SERVER, failure { missing.first.download(gone, target) {} })
        assertFalse(target.exists())
    }

    @Test fun oversizedAndUntrustedDownloadsNeverContactAServer() {
        val target = File(temp.root, "deft.apk")
        val (source, server) = source { ok("abc") }
        val url = "${server.origin}/asset"
        val asset = ReleaseAsset("deft.apk", url, 3, null)
        listOf(asset.copy(size = MAX_APK_BYTES + 1), asset.copy(size = 0), asset.copy(url = "not a url")).forEach {
            assertEquals(it.toString(), UpdateError.UNTRUSTED, failure { source.download(it, target) {} })
        }
        val strict = GitHubReleases(context)
        assertEquals(UpdateError.UNTRUSTED, failure { strict.download(asset, target) {} })
        assertEquals(emptyList<List<String>>(), server.requests)
        assertFalse(target.exists())
    }

    @Test fun aRedirectToAnUntrustedHostIsNotFollowed() {
        val target = File(temp.root, "deft.apk")
        val (source, server) =
            source({ it.encodedPath == "/asset" }) { path ->
                if (path == "/asset") status("302 Found", "Location: /elsewhere\r\n") else ok("abc")
            }
        val asset = ReleaseAsset("deft.apk", "${server.origin}/asset", 3, null)
        assertEquals(UpdateError.UNTRUSTED, failure { source.download(asset, target) {} })
        assertEquals(listOf("GET /asset HTTP/1.1"), server.requests.map { it.first() })
        assertFalse(target.exists())
    }
}
