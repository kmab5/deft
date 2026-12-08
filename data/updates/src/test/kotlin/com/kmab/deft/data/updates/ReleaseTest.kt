package com.kmab.deft.data.updates

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val DOWNLOADS = "https://github.com/kmab5/deft/releases/download/v1.2.0-1"
private val allAbis = listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")

private fun assetJson(
    name: String,
    extra: String = "",
) = """{"name":"$name","size":1000,"browser_download_url":"$DOWNLOADS/$name"$extra}"""

private fun releaseJson(
    tag: String = "v1.2.0-1",
    flags: String = "",
    assets: List<String> = listOf(assetJson("deft-1.2.0.apk")) + allAbis.map { assetJson("deft-1.2.0-$it.apk") },
) = """{"tag_name":"$tag",$flags"body":"Fixes.","assets":[${assets.joinToString(",")}]}"""

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReleaseTest {
    @Test fun tagsFollowTheBuildVersionCode() {
        assertEquals(ReleaseVersion("1.1.0", 1_010_001), parseReleaseTag("v1.1.0-1"))
        assertEquals(ReleaseVersion("12.34.56", 12_345_678), parseReleaseTag("v12.34.56-78"))
        assertEquals(ReleaseVersion("2146.99.99", 2_146_999_999), parseReleaseTag("v2146.99.99-99"))
    }

    @Test fun tagsThatTheBuildWouldRejectAreNotReleases() {
        val rejected = listOf("1.1.0-1", "v1.1.0", "v1.1.0-0", "v1.1.0-100", "v1.100.0-1", "v01.1.0-1", "v2147.0.0-1")
        (rejected + listOf("v1.1-1", "nightly", "")).forEach { assertNull(it, parseReleaseTag(it)) }
    }

    @Test fun aBuildOfTheSameVersionIsNewerOnlyByItsBuildNumber() {
        val installed = parseReleaseTag("v1.1.0-2")!!.code
        assertTrue(parseReleaseTag("v1.1.0-3")!!.code > installed)
        assertTrue(parseReleaseTag("v1.1.1-1")!!.code > installed)
        assertFalse(parseReleaseTag("v1.1.0-2")!!.code > installed)
        assertFalse(parseReleaseTag("v1.0.9-9")!!.code > installed)
    }

    @Test fun theFirstSupportedAbiWithAnAssetWinsOverTheUniversalApk() {
        val assets = (allAbis.map { "deft-1.2.0-$it.apk" } + "deft-1.2.0.apk").map { ReleaseAsset(it, it, 1, null) }
        allAbis.forEach { assertEquals("deft-1.2.0-$it.apk", chooseAsset(assets, "1.2.0", listOf(it))?.name) }
        assertEquals("deft-1.2.0-x86.apk", chooseAsset(assets, "1.2.0", listOf("mips", "x86", "arm64-v8a"))?.name)
        assertEquals("deft-1.2.0.apk", chooseAsset(assets, "1.2.0", listOf("riscv64"))?.name)
        assertEquals("deft-1.2.0.apk", chooseAsset(assets, "1.2.0", emptyList())?.name)
        assertNull(chooseAsset(assets, "1.3.0", allAbis))
        assertNull(chooseAsset(assets.dropLast(1), "1.2.0", listOf("riscv64")))
    }

    @Test fun aPublishedReleaseYieldsTheAssetForThisDeviceAndItsDigest() {
        val digest = "AB".repeat(32)
        val split = "deft-1.2.0-x86_64.apk"
        val assets = listOf(assetJson("deft-1.2.0.apk"), assetJson(split, ""","digest":"sha256:$digest""""))
        val release = parseRelease(releaseJson(assets = assets), listOf("x86_64", "x86"))!!
        assertEquals(ReleaseVersion("1.2.0", 1_020_001), release.version)
        assertEquals("Fixes.", release.notes)
        assertEquals(ReleaseAsset(split, "$DOWNLOADS/$split", 1000, digest.lowercase()), release.asset)
        assertNull(parseRelease(releaseJson(assets = assets), listOf("arm64-v8a"))!!.asset.sha256)
    }

    @Test fun draftsPrereleasesOddTagsAndMissingApksAreIgnored() {
        assertNull(parseRelease(releaseJson(flags = """"draft":true,"""), allAbis))
        assertNull(parseRelease(releaseJson(flags = """"prerelease":true,"""), allAbis))
        assertNull(parseRelease(releaseJson(tag = "nightly"), allAbis))
        assertNull(parseRelease(releaseJson(assets = emptyList()), allAbis))
        assertNull(parseRelease("""{"tag_name":"v1.2.0-1"}""", allAbis))
        assertNull(parseRelease(releaseJson(assets = listOf(assetJson("deft-1.2.0.apk.sha256"), "7", "null")), allAbis))
    }

    @Test fun assetsThatAreUnusableOrHostedElsewhereAreSkipped() {
        val name = "deft-1.2.0.apk"
        val elsewhere = """{"name":"$name","size":1000,"browser_download_url":"https://example.com/$name"}"""
        val http = DOWNLOADS.replace("https", "http")
        val plain = """{"name":"$name","size":1000,"browser_download_url":"$http/$name"}"""
        val huge = """{"name":"$name","size":${MAX_APK_BYTES + 1},"browser_download_url":"$DOWNLOADS/$name"}"""
        val empty = """{"name":"$name","size":0,"browser_download_url":"$DOWNLOADS/$name"}"""
        listOf(elsewhere, plain, huge, empty).forEach {
            assertNull(it, parseRelease(releaseJson(assets = listOf(it)), allAbis))
        }
        val oddDigest = assetJson("deft-1.2.0.apk", ""","digest":"md5:abcd"""")
        assertNull(parseRelease(releaseJson(assets = listOf(oddDigest)), allAbis)!!.asset.sha256)
        val nullDigest = assetJson("deft-1.2.0.apk", ""","digest":null""")
        assertNull(parseRelease(releaseJson(assets = listOf(nullDigest)), allAbis)!!.asset.sha256)
    }

    @Test fun garbageIsAnUnreadableResponse() {
        listOf("", "<html>rate limited</html>", "[]", "{", """{"message":"Not Found"}""").forEach {
            val failure = assertThrows(it, UpdateException::class.java) { parseRelease(it, allAbis) }
            assertEquals(it, UpdateError.UNREADABLE, failure.error)
        }
        assertNull(parseRelease("""{"tag_name":7,"assets":{}}""", allAbis))
    }

    @Test fun releaseNotesStayPlainAndBounded() {
        assertEquals("", parseRelease(releaseJson().replace("\"Fixes.\"", "null"), allAbis)!!.notes)
        val notes = plainNotes("  one\r\ntwo\u0000 [link](https://example.com) <b>\u001b  ")
        assertEquals("one\ntwo [link](https://example.com) <b>", notes)
        val long = plainNotes("x".repeat(5000))
        assertEquals(2001, long.length)
        assertTrue(long.endsWith("…"))
    }

    @Test fun downloadsStayOnGitHubOverHttps() {
        assertTrue(isReleaseAssetUrl("$DOWNLOADS/deft-1.2.0.apk"))
        assertFalse(isReleaseAssetUrl("https://github.com/someone/else/releases/download/v1/deft-1.2.0.apk"))
        assertFalse(isReleaseAssetUrl("https://github.com.example.com/kmab5/deft/releases/download/v1/deft.apk"))
        assertFalse(isReleaseAssetUrl("not a url"))
        assertTrue(isTrustedDownloadUrl("https://release-assets.githubusercontent.com/x?sig=1".toHttpUrl()))
        assertTrue(isTrustedDownloadUrl("https://objects.githubusercontent.com/x".toHttpUrl()))
        assertFalse(isTrustedDownloadUrl("http://objects.githubusercontent.com/x".toHttpUrl()))
        assertFalse(isTrustedDownloadUrl("https://githubusercontent.com.example.com/x".toHttpUrl()))
        assertFalse(isTrustedDownloadUrl("https://evilgithubusercontent.com/x".toHttpUrl()))
    }
}
