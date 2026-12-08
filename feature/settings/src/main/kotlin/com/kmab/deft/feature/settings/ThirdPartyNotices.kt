package com.kmab.deft.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Discover the notices actually shipped in the installed release, including Java resource notices. */
internal fun packagedNotice(path: String): Boolean {
    val name = path.substringAfterLast('/').lowercase()
    return path.startsWith("assets/licenses/") || path.startsWith("licenses/") ||
        name.startsWith("license") || name == "notice" || name.startsWith("notice.")
}

@Composable
internal fun ThirdPartyNotices(onBack: () -> Unit) {
    val apk = LocalContext.current.applicationInfo.sourceDir
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val leave = { if (selected == null) onBack() else selected = null }
    BackHandler(onBack = leave)
    // The list and its scroll position outlive an opened notice, so going back lands where the reader was.
    val entries by produceState<List<NoticeEntry>?>(null, apk) {
        value = withContext(Dispatchers.IO) { readNoticeEntries(apk) }
    }
    val listScroll = rememberScrollState()
    val path = selected
    if (path == null) {
        NoticeList(entries, listScroll, leave) { selected = it.path }
    } else {
        val blocks by produceState<List<NoticeBlock>?>(null, apk, path) {
            value = withContext(Dispatchers.IO) { readNoticeBlocks(apk, path) }
        }
        NoticeDetail(entries?.firstOrNull { it.path == path } ?: noticeEntry(path), blocks, leave)
    }
}

private const val HEAD_CHARS = 2000

private fun readNoticeEntries(apk: String): List<NoticeEntry> =
    try {
        ZipFile(apk).use { zip ->
            zip
                .entries()
                .asSequence()
                .filter { !it.isDirectory && packagedNotice(it.name) }
                .map { noticeEntry(it.name, zip.head(it)) }
                .toList()
        }
    } catch (_: IOException) {
        emptyList()
    }

// The start of the text is read only when the file name does not already name the license.
private fun ZipFile.head(entry: ZipEntry): String {
    if (licenseKind(entry.name) != null) return ""
    return getInputStream(entry).bufferedReader().use { reader ->
        val buffer = CharArray(HEAD_CHARS)
        val count = reader.read(buffer)
        if (count > 0) String(buffer, 0, count) else ""
    }
}

private fun readNoticeBlocks(
    apk: String,
    path: String,
): List<NoticeBlock> =
    try {
        ZipFile(apk).use { zip -> formatNotice(zip.text(path)) }
    } catch (_: IOException) {
        emptyList()
    }

private fun ZipFile.text(path: String): String {
    val entry = getEntry(path) ?: return ""
    return getInputStream(entry).bufferedReader().use { it.readText() }
}
