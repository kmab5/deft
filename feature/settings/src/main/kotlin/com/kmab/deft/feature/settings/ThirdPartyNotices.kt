package com.kmab.deft.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.zip.ZipFile

/** Discover the notices actually shipped in the installed release, including Java resource notices. */
internal fun packagedNotice(path: String): Boolean {
    val name = path.substringAfterLast('/').lowercase()
    return path.startsWith("assets/licenses/") || path.startsWith("licenses/") ||
        name.startsWith("license") || name == "notice" || name.startsWith("notice.")
}

private fun noticeTitle(path: String): String {
    val file = path.substringAfterLast('/')
    val name = file.removeSuffix(".txt").removeSuffix(".md")
    return when {
        name == "native-pages" -> "PDFium, DjVuLibre and supporting libraries"
        name.startsWith("LICENSE-") -> name.removePrefix("LICENSE-")
        name.equals("license", true) || name.equals("notice", true) -> path.substringBeforeLast('/').replace('/', ' ')
        else -> name.replace('-', ' ')
    }
}

@Composable
internal fun ThirdPartyNotices(onBack: () -> Unit) {
    val apk = LocalContext.current.applicationInfo.sourceDir
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val leave = { if (selected == null) onBack() else selected = null }
    BackHandler(onBack = leave)
    val path = selected
    val rows by produceState<List<String>?>(null, apk, path) {
        value = null
        value = withContext(Dispatchers.IO) { readNotices(apk, path) }
    }
    key(path) {
        SettingsPage("third-party licenses", leave) {
            val content = rows
            when {
                content == null -> Text("Loading licenses…")
                content.isEmpty() -> Text("The packaged notices could not be read.")
                path == null ->
                    content.forEach { item ->
                        DeftButton(noticeTitle(item), { selected = item }, style = DeftButtonStyle.Secondary)
                    }
                else -> {
                    Text(noticeTitle(path), style = DeftTypography.title)
                    content.forEach { Text(it, style = DeftTypography.body) }
                }
            }
        }
    }
}

private const val LINES_PER_BLOCK = 24

private fun readNotices(
    apk: String,
    selected: String?,
): List<String> =
    try {
        ZipFile(apk).use { zip ->
            if (selected == null) {
                zip
                    .entries()
                    .asSequence()
                    .filter { !it.isDirectory && packagedNotice(it.name) }
                    .map { it.name }
                    .sortedBy { noticeTitle(it).lowercase() }
                    .toList()
            } else {
                zip.noticeText(selected)
            }
        }
    } catch (_: IOException) {
        emptyList()
    }

private fun ZipFile.noticeText(path: String): List<String> {
    val entry = getEntry(path) ?: return emptyList()
    return getInputStream(entry).bufferedReader().useLines { lines ->
        // Keep long license texts within Android's accessible text layout limits.
        lines.chunked(LINES_PER_BLOCK).map { it.joinToString("\n") }.toList()
    }
}
