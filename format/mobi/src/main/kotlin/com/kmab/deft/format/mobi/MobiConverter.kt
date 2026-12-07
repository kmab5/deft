package com.kmab.deft.format.mobi

import com.kmab.deft.core.model.BookConverter
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.MetadataException
import java.io.File
import java.io.InputStream
import java.util.zip.ZipOutputStream

object MobiConverter : BookConverter {
    override val formats = setOf(BookFormat.MOBI, BookFormat.AZW, BookFormat.AZW3)
    override val version = 2

    override fun extract(
        input: InputStream,
        fileName: String,
    ) = mobiMetadata(input)

    override fun convert(
        input: InputStream,
        fileName: String,
        out: File,
    ) {
        val staging =
            java.nio.file.Files
                .createTempDirectory(out.absoluteFile.parentFile.toPath(), "kindle-")
                .toFile()
        val spool = staging.resolve("source.pdb")
        try {
            spool.outputStream().use { input.copyTo(it) }
            val metadata = spool.inputStream().use(::mobiMetadata)
            if (metadata.drmProtected) throw MetadataException("This book is protected.")
            ZipOutputStream(out.outputStream().buffered()).use { archive ->
                val epub = MobiEpub(archive, metadata.title ?: fileName.substringBeforeLast('.'), staging)
                val status = MobiNative.decode(spool.absolutePath, epub)
                if (status != 0) throw MetadataException("Could not decode this Kindle book (libmobi $status).")
                epub.finish()
            }
        } finally {
            staging.deleteRecursively()
        }
    }
}

internal object MobiNative {
    init {
        System.loadLibrary("deftmobi")
    }

    external fun decode(
        path: String,
        output: MobiEpub,
    ): Int

    external fun language(code: Int): String?
}
