package com.kmab.deft.data.exchange

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.kmab.deft.core.model.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.util.UUID

class ExportShareProvider : FileProvider()

internal data class ExportFile(
    val file: File,
    val mime: String,
) {
    fun createDocument(): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, file.name)
        }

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
    format: ExportFormat,
    unmatched: Boolean,
    privacy: ExportPrivacy,
): ExportFile {
    val now = Instant.now()
    val day = now.atZone(zone).toLocalDate()
    // Each grant refers to exactly the content approved in its own preview.
    val directory = File(context.cacheDir, "exchange/${UUID.randomUUID()}")
    val (filename, mime) =
        when (format) {
            ExportFormat.Profile -> "deft-profile-$day.json" to "application/json"
            ExportFormat.Goodreads -> "deft-books-$day.csv" to "text/csv"
            ExportFormat.StoryGraph -> "deft-storygraph-$day.csv" to "text/csv"
            ExportFormat.Hardcover -> "deft-hardcover-$day.csv" to "text/csv"
        }
    val output = ExportFile(File(directory, filename), mime)
    val content =
        if (format == ExportFormat.Profile) {
            val version =
                context.packageManager
                    .getPackageInfo(context.packageName, 0)
                    .versionName
                    .orEmpty()
            ProfileExporter(this).model(privacy, version, now).toString(2)
        } else {
            CatalogCsv.write(this, unmatched, privacy.reviews, privacy.categories, format)
        }
    check(directory.mkdirs())
    try {
        output.file.writeText(content)
        return output
    } catch (error: java.io.IOException) {
        discardExportFile(output.file)
        throw error
    }
}

/** The picker or share receiver owns the file only after Android accepts its intent. */
internal suspend fun deliverExport(
    prepare: () -> ExportFile,
    launch: (ExportFile) -> Unit,
) {
    var ownedFile: ExportFile? = null
    try {
        val prepared = withContext(Dispatchers.IO) { prepare().also { ownedFile = it } }
        launch(prepared)
        ownedFile = null
    } finally {
        ownedFile?.let { discardExportFile(it.file) }
    }
}

internal fun discardExportFile(file: File) {
    file.delete()
    file.parentFile?.delete()
}
