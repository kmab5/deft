package com.kmab.deft.data.backup

import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal data class BackupInfo(
    val created: Instant,
    val books: Int,
    val version: Int,
)

internal object BackupArchive {
    private const val MAX_ENTRIES = 200_000
    private const val METADATA_BYTES = 16L * 1024 * 1024
    private const val MAX_BYTES = 16L * 1024 * 1024 * 1024
    private const val MAX_FONT_BYTES = 20L * 1024 * 1024
    private const val MAX_FONT_LABEL_BYTES = 512L
    private val fixed = setOf("manifest.json", "deft.db", "settings.pb", DEFERRED_FOLDERS)
    private val assetName = Regex("[a-zA-Z0-9_-]+\\.(jpg|jpeg|png|webp|label|otf|ttf)")

    fun isAsset(name: String) =
        name.substringBefore('/') in assetDirectories && assetName.matches(name.substringAfter('/'))

    fun copySource(
        input: InputStream,
        target: File,
    ) {
        val available = minOf(MAX_BYTES, requireNotNull(target.parentFile).usableSpace)
        target.outputStream().use { out ->
            copyChecked(input, out, available, CRC32())
        }
    }

    fun write(
        entries: Map<String, File>,
        output: OutputStream,
    ) {
        ZipOutputStream(output.buffered()).use { zip ->
            entries.forEach { (name, file) ->
                require(name in fixed || isAsset(name))
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun unpack(
        archive: File,
        stage: File,
    ): BackupInfo {
        val seen = mutableSetOf<String>()
        var total = 0L
        ZipFile(archive).use { zip ->
            require(zip.size() in 1..MAX_ENTRIES) { "Invalid backup entry count." }
            zip.entries().asSequence().forEach { entry ->
                val name = entry.name
                require((name in fixed || isAsset(name)) && seen.add(name)) { "Unexpected or duplicate backup entry." }
                val limit = minOf(entryLimit(name), MAX_BYTES - total)
                require(
                    entry.size in 0..limit && entry.size <= stage.usableSpace,
                ) { "Backup exceeds available storage." }
                extractEntry(zip, entry, File(stage, name))
                total += entry.size
            }
        }
        require(seen.containsAll(fixed)) { "Incomplete Deft backup." }
        val manifest = JSONObject(File(stage, "manifest.json").readText())
        require(manifest.getInt("schemaVersion") == 1) { "Unsupported backup format." }
        require(manifest.getString("appVersion").isNotBlank()) { "Missing backup app version." }
        val folderNames = manifest.getJSONArray("libraryFolders")
        for (i in 0 until folderNames.length()) {
            require(folderNames.get(i) is String) { "Invalid backup folder list." }
        }
        if (manifest.has("weeklyRetention")) {
            val keep = manifest.getInt("weeklyRetention")
            require(keep > 0) { "Invalid weekly retention." }
            File(stage, WEEKLY_RETENTION).writeText(keep.toString())
        }
        return BackupInfo(
            Instant.parse(manifest.getString("createdAt")),
            manifest.getInt("bookCount"),
            manifest.getInt("databaseVersion"),
        )
    }

    private fun entryLimit(name: String): Long =
        when {
            name.startsWith("reader-fonts/") && name.endsWith(".label") -> MAX_FONT_LABEL_BYTES
            name.startsWith("reader-fonts/") -> MAX_FONT_BYTES
            name in fixed && name != "deft.db" -> METADATA_BYTES
            else -> MAX_BYTES
        }

    private fun extractEntry(
        zip: ZipFile,
        entry: ZipEntry,
        file: File,
    ) {
        file.parentFile?.mkdirs()
        val crc = CRC32()
        val bytes =
            file.outputStream().use { out ->
                zip.getInputStream(entry).use { input -> copyChecked(input, out, entry.size, crc) }
            }
        require(bytes == entry.size && crc.value == entry.crc) { "Damaged backup entry." }
    }

    private fun copyChecked(
        input: InputStream,
        out: OutputStream,
        limit: Long,
        crc: CRC32,
    ): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) return total
            total += read
            require(total <= limit) { "Damaged backup entry length." }
            out.write(buffer, 0, read)
            crc.update(buffer, 0, read)
        }
    }
}
