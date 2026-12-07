package com.kmab.deft.data.matching

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenLibraryTest {
    @Test fun userAgentNamesTheInstalledVersionAndTheProjectUrl() {
        assertEquals("Deft/1.0.1 (https://github.com/kmab5/deft)", deftUserAgent("1.0.1"))
        assertEquals("Deft/unknown (https://github.com/kmab5/deft)", deftUserAgent(null))
    }

    @Test fun incompleteAlgorithmEditionsDoNotDiscardUsableResultsOrCountAsComplete() {
        val result =
            parseSearch(
                """{"numFound":2,"docs":[
                {"key":"/books/OL22235116M","work_key":["OL9146967W"],"title":"Algorithms","isbn":["9780618640157"]},
                {"key":"/books/OL10087127M","title":"Algorithmics"}]}""",
            )
        assertEquals(listOf("OL22235116M"), result.editions.map { it.id })
        assertFalse(result.complete)
    }

    @Test fun identicalSearchUsesDiskCacheAfterServerCloses() =
        runBlocking {
            val context: Context = ApplicationProvider.getApplicationContext()
            shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).versionName = "1.2.3"
            val executor = Executors.newSingleThreadExecutor()
            val listener = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
            val endpoint = "http://127.0.0.1:${listener.localPort}/search/editions.json".toHttpUrl()
            try {
                val request =
                    executor.submit<List<String>> {
                        listener.accept().use { socket ->
                            val input = socket.getInputStream().bufferedReader()
                            val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                            val body = """{"numFound":0,"numFoundExact":true,"docs":[]}"""
                            socket.getOutputStream().bufferedWriter().use { output ->
                                output.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n")
                                output.write("Content-Length: ${body.length}\r\nConnection: close\r\n\r\n$body")
                            }
                            headers
                        }
                    }
                val provider = OpenLibrary(context, endpoint)
                val lookup = Lookup("Private local title", "Local writer", "9780441172719")
                val first = provider.search(lookup)
                listener.close()
                assertEquals(first, provider.search(lookup))
                val headers = request.get(5, TimeUnit.SECONDS)
                assertTrue(headers.first().contains("9780441172719"))
                assertTrue(headers.none { it.contains("Private") || it.contains("writer") })
                assertTrue(headers.contains("User-Agent: Deft/1.2.3 (https://github.com/kmab5/deft)"))
            } finally {
                listener.close()
                executor.shutdownNow()
            }
            Unit
        }
}
