package com.kmab.deft.data.exchange

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.kmab.deft.core.model.BookFormat
import java.io.File
import java.time.Instant
import java.util.UUID

class ExportShareProvider : FileProvider()

internal data class ExportFile(
    val file: File,
    val mime: String,
) {
    fun chooser(context: Context): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.exchange", file)
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        return Intent.createChooser(intent, "share export")
    }

    companion object {
        fun save(
            context: Context,
            source: File,
            destination: Uri,
        ) {
            val resolver = context.contentResolver
            val name =
                resolver.query(destination, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: destination.lastPathSegment
            require(name == null || BookFormat.fromFileName(name) == null) { "Choose an export document." }
            requireNotNull(resolver.openOutputStream(destination, "wt")).use { output ->
                source.inputStream().use { it.copyTo(output) }
            }
        }
    }
}

internal fun ExportSnapshot.prepareFile(
    context: Context,
    csv: Boolean,
    unmatched: Boolean,
    privacy: ExportPrivacy,
): ExportFile {
    val now = Instant.now()
    val day = now.atZone(zone).toLocalDate()
    // Each grant refers to exactly the content approved in its own preview.
    val directory = File(context.cacheDir, "exchange/${UUID.randomUUID()}")
    check(directory.mkdirs())
    if (csv) {
        val file = File(directory, "deft-books-$day.csv")
        file.writeText(GoodreadsCsv.write(this, unmatched, privacy.reviews))
        return ExportFile(file, "text/csv")
    }
    val version =
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            .orEmpty()
    val file = File(directory, "deft-profile-$day.json")
    file.writeText(ProfileExporter(this).model(privacy, version, now).toString(2))
    return ExportFile(file, "application/json")
}
