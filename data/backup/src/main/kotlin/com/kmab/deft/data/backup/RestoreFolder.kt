package com.kmab.deft.data.backup

import android.net.Uri
import android.provider.DocumentsContract
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kmab.deft.core.database.entity.ExcludedFolderEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal data class RestoreFolder(
    val uri: String,
    val name: String,
    val exclusions: Map<String, String>,
) {
    val displayPath: String
        get() {
            val tree = Uri.parse(uri)
            val path = DocumentsContract.getTreeDocumentId(tree)
            return if (tree.authority == "com.android.externalstorage.documents") path else "$name ($path)"
        }

    fun exclusionsFor(target: Uri): List<ExcludedFolderEntity> {
        val oldRoot = DocumentsContract.getTreeDocumentId(Uri.parse(uri)).trimEnd('/')
        val newRoot = DocumentsContract.getTreeDocumentId(target).trimEnd('/')
        val oldPrefix = if (oldRoot.endsWith(':')) oldRoot else "$oldRoot/"
        val newPrefix = if (newRoot.endsWith(':')) newRoot else "$newRoot/"
        return exclusions.mapNotNull { (id, label) ->
            val mapped =
                when {
                    target.toString() == uri -> id
                    id.startsWith(oldPrefix) -> newPrefix + id.removePrefix(oldPrefix)
                    else -> null // Opaque document IDs belong only to their original provider.
                }
            mapped?.let { ExcludedFolderEntity(target.toString(), it, label) }
        }
    }
}

internal fun readFolders(file: File): List<RestoreFolder> {
    if (!file.isFile) return emptyList()
    val array = JSONArray(file.readText())
    return (0 until array.length()).map { i ->
        val row = array.getJSONObject(i)
        val exclusions = row.getJSONObject("exclusions")
        val uri = row.getString("uri")
        require(
            Uri.parse(uri).scheme == "content" && DocumentsContract.isTreeUri(Uri.parse(uri)),
        ) { "Invalid library folder." }
        RestoreFolder(uri, row.getString("name"), exclusions.keys().asSequence().associateWith(exclusions::getString))
    }
}

internal fun writeFolders(
    file: File,
    folders: List<RestoreFolder>,
) {
    val array = JSONArray()
    folders.forEach {
        array.put(JSONObject().put("uri", it.uri).put("name", it.name).put("exclusions", JSONObject(it.exclusions)))
    }
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeText(array.toString())
    tmp.atomicMove(file)
}

internal fun allFolders(
    db: SupportSQLiteDatabase,
    deferred: List<RestoreFolder>,
): List<RestoreFolder> =
    db.query("SELECT treeUri,displayName FROM library_folders ORDER BY addedAt,treeUri").use { rows ->
        buildList {
            while (rows.moveToNext()) {
                val uri = rows.getString(0)
                val query = "SELECT documentId,displayPath FROM excluded_folders WHERE treeUri=?"
                val exclusions =
                    db.query(query, arrayOf(uri)).use { items ->
                        buildMap { while (items.moveToNext()) put(items.getString(0), items.getString(1)) }
                    }
                add(RestoreFolder(uri, rows.getString(1), exclusions))
            }
            addAll(deferred)
        }.distinctBy { it.uri }
    }
