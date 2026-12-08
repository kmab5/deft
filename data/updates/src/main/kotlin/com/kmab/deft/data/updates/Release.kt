package com.kmab.deft.data.updates

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

internal data class ReleaseVersion(
    val name: String,
    val code: Long,
)

internal data class ReleaseAsset(
    val name: String,
    val url: String,
    val size: Long,
    val sha256: String?,
)

internal data class Release(
    val version: ReleaseVersion,
    val notes: String,
    val asset: ReleaseAsset,
)

internal enum class UpdateError(
    val message: String,
) {
    OFFLINE("Couldn't reach GitHub. Check your connection and try again."),
    RATE_LIMITED("GitHub is limiting requests from this network. Try again later."),
    UNREADABLE("GitHub sent a response Deft couldn't read."),
    SERVER("GitHub couldn't answer right now. Try again later."),
    DOWNLOAD("The download didn't finish. Try again."),
    UNTRUSTED("The download didn't match the release, so Deft deleted it."),
    INSTALL("Android couldn't install the update."),
}

internal class UpdateException(
    val error: UpdateError,
    cause: Throwable? = null,
) : IOException(error.message, cause)

internal const val MAX_APK_BYTES = 300L * 1024 * 1024
private const val MAX_NOTES = 2000
private const val MAX_MAJOR = 2146
private const val MAJOR_STEP = 1_000_000
private const val FEATURE_STEP = 10_000
private const val FIX_STEP = 100
private const val RELEASE_PATH = "/kmab5/deft/releases/download/"

private val releaseTag = Regex("v(0|[1-9][0-9]{0,3})\\.(0|[1-9][0-9]?)\\.(0|[1-9][0-9]?)-([1-9][0-9]?)")
private val sha256Digest = Regex("sha256:([0-9a-fA-F]{64})")

/** Reads a `vA.B.C-D` tag the way the build derives the version code. Anything else is not a release. */
internal fun parseReleaseTag(tag: String): ReleaseVersion? =
    releaseTag
        .matchEntire(tag)
        ?.groupValues
        ?.drop(1)
        ?.map(String::toLong)
        ?.takeIf { it.first() <= MAX_MAJOR }
        ?.let { parts ->
            val (major, feature, fix) = parts
            ReleaseVersion(
                "$major.$feature.$fix",
                major * MAJOR_STEP + feature * FEATURE_STEP + fix * FIX_STEP + parts.last(),
            )
        }

/** The latest release, or null when it is a draft, a prerelease, oddly tagged or has no APK for this device. */
internal fun parseRelease(
    text: String,
    abis: List<String>,
): Release? =
    try {
        val json = JSONObject(text)
        val version =
            parseReleaseTag(json.getString("tag_name"))
                .takeUnless { json.optBoolean("draft") || json.optBoolean("prerelease") }
        val asset = version?.let { chooseAsset(parseAssets(json.optJSONArray("assets")), it.name, abis) }
        if (version == null || asset == null) null else Release(version, plainNotes(text(json, "body")), asset)
    } catch (e: JSONException) {
        throw UpdateException(UpdateError.UNREADABLE, e)
    }

/** The APK for the first ABI this device prefers, or the universal APK. */
internal fun chooseAsset(
    assets: List<ReleaseAsset>,
    versionName: String,
    abis: List<String>,
): ReleaseAsset? {
    val named = assets.associateBy { it.name }
    return abis.firstNotNullOfOrNull { named["deft-$versionName-$it.apk"] } ?: named["deft-$versionName.apk"]
}

/** Only GitHub's own release download path for this project may start a download. */
internal fun isReleaseAssetUrl(url: String): Boolean {
    val parsed = url.toHttpUrlOrNull()
    return parsed != null &&
        parsed.isHttps &&
        parsed.host == "github.com" &&
        parsed.encodedPath.startsWith(RELEASE_PATH)
}

/** GitHub hands release downloads to its own storage hosts. Nothing else may serve one. */
internal fun isTrustedDownloadUrl(url: HttpUrl): Boolean =
    url.isHttps && (url.host == "github.com" || url.host.endsWith(".githubusercontent.com"))

/** Release notes arrive from the network, so they stay plain, bounded text. */
internal fun plainNotes(body: String): String {
    val plain =
        body
            .replace("\r\n", "\n")
            .filter { it == '\n' || it == '\t' || !it.isISOControl() }
            .trim()
    return if (plain.length > MAX_NOTES) plain.take(MAX_NOTES).trimEnd() + "…" else plain
}

private fun parseAssets(assets: JSONArray?): List<ReleaseAsset> =
    (0 until (assets?.length() ?: 0))
        .mapNotNull { assets?.optJSONObject(it) }
        .map { json ->
            ReleaseAsset(
                name = text(json, "name"),
                url = text(json, "browser_download_url"),
                size = json.optLong("size", -1),
                sha256 =
                    sha256Digest
                        .matchEntire(text(json, "digest"))
                        ?.groupValues
                        ?.get(1)
                        ?.lowercase(),
            )
        }.filter { it.size in 1..MAX_APK_BYTES && isReleaseAssetUrl(it.url) }

private fun text(
    json: JSONObject,
    name: String,
): String = if (json.isNull(name)) "" else json.optString(name)
