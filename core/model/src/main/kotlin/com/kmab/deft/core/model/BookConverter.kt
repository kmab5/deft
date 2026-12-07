package com.kmab.deft.core.model

import java.io.File
import java.io.InputStream

/** Writes a local EPUB. Increment the version when its reading order or locators can change. */
interface BookConverter : MetadataExtractor {
    val version: Int

    fun convert(
        input: InputStream,
        fileName: String,
        out: File,
    )
}
