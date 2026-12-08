package com.kmab.deft.data.updates

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject

/** What Android reports about an APK: who it claims to be and who signed it. */
internal data class ApkIdentity(
    val packageName: String,
    val versionCode: Long,
    val signers: Set<String>,
)

internal interface ApkInspector {
    fun installed(): ApkIdentity

    /** Null when Android cannot read [file] as an APK. */
    fun archive(file: File): ApkIdentity?
}

internal enum class ApkRejection { SIZE, DIGEST, UNREADABLE, PACKAGE, VERSION, SIGNATURE }

internal const val DEFT_PACKAGE = "com.kmab.deft"
private const val HASH_BUFFER_BYTES = 64 * 1024

/** Why [file] must not reach the installer, or null when it is the published update for this install. */
internal fun checkDownload(
    file: File,
    asset: ReleaseAsset,
    inspector: ApkInspector,
): ApkRejection? =
    when {
        !file.isFile || file.length() != asset.size -> ApkRejection.SIZE
        asset.sha256 != null && sha256(file) != asset.sha256 -> ApkRejection.DIGEST
        else -> checkIdentity(inspector.installed(), inspector.archive(file))
    }

internal fun checkIdentity(
    installed: ApkIdentity,
    archive: ApkIdentity?,
): ApkRejection? =
    when {
        archive == null -> ApkRejection.UNREADABLE
        archive.packageName != DEFT_PACKAGE || archive.packageName != installed.packageName -> ApkRejection.PACKAGE
        archive.versionCode <= installed.versionCode -> ApkRejection.VERSION
        installed.signers.isEmpty() || archive.signers != installed.signers -> ApkRejection.SIGNATURE
        else -> null
    }

internal fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(HASH_BUFFER_BYTES)
    file.inputStream().use { input ->
        var read = input.read(buffer)
        while (read != -1) {
            digest.update(buffer, 0, read)
            read = input.read(buffer)
        }
    }
    return hex(digest.digest())
}

private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

internal class PackageApkInspector
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : ApkInspector {
        @Suppress("DEPRECATION") // The replacement overloads need API 33.
        override fun installed(): ApkIdentity =
            identity(context.packageManager.getPackageInfo(context.packageName, SIGNING_FLAGS))

        @Suppress("DEPRECATION") // The replacement overloads need API 33.
        override fun archive(file: File): ApkIdentity? =
            context.packageManager
                .getPackageArchiveInfo(file.path, SIGNING_FLAGS)
                ?.let(::identity)

        @Suppress("DEPRECATION") // Android 8 has neither the long version code nor signing info.
        private fun identity(info: PackageInfo): ApkIdentity {
            val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            val certificates = (if (modern) modernSigners(info) else null) ?: info.signatures
            return ApkIdentity(
                packageName = info.packageName,
                versionCode = if (modern) info.longVersionCode else info.versionCode.toLong(),
                signers =
                    certificates
                        .orEmpty()
                        .map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }
                        .toSet(),
            )
        }

        @RequiresApi(Build.VERSION_CODES.P)
        private fun modernSigners(info: PackageInfo): Array<Signature>? {
            val signing = info.signingInfo ?: return null
            return if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
        }

        private companion object {
            // Some Android versions fill only one of the two for an APK file, so both are requested.
            @Suppress("DEPRECATION")
            @SuppressLint("InlinedApi") // An inlined constant; Android 8 ignores the flag it does not know.
            const val SIGNING_FLAGS = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        }
    }
