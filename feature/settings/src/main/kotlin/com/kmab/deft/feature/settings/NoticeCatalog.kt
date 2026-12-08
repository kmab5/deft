package com.kmab.deft.feature.settings

/** Sections of the license list, in display order. [Other] catches every notice no rule recognises. */
internal enum class NoticeGroup(
    val heading: String,
) {
    Fonts("fonts"),
    Engines("reading engines"),
    Libraries("android & kotlin libraries"),
    Other("other"),
}

internal enum class LicenseKind(
    val label: String,
    val spoken: String,
) {
    Ofl("OFL-1.1", "SIL Open Font License"),
    Apache2("Apache-2.0", "Apache License 2.0"),
    Bsd3("BSD-3-Clause", "BSD 3-Clause License"),
    Bsd("BSD", "BSD License"),
    Mit("MIT", "MIT License"),
    Isc("ISC", "ISC License"),
    Lgpl3("LGPL-3.0", "GNU Lesser General Public License 3.0"),
    Lgpl("LGPL", "GNU Lesser General Public License"),
    Gpl2Plus("GPL-2.0+", "GNU General Public License 2.0 or later"),
    Gpl("GPL", "GNU General Public License"),
    Mpl("MPL", "Mozilla Public License"),
    Multiple("several", "several licenses"),
}

internal data class NoticeEntry(
    val path: String,
    val title: String,
    val group: NoticeGroup,
    val kind: LicenseKind?,
) {
    /** What a screen reader says for the tile that opens this notice. */
    val description: String
        get() = listOfNotNull(title, kind?.spoken, "open license text").joinToString(", ")
}

/** Describe a packaged notice from its path and, when the name says too little, the start of its text. */
internal fun noticeEntry(
    path: String,
    head: String = "",
): NoticeEntry {
    val title = noticeTitle(path)
    return NoticeEntry(path, title, noticeGroup(path, title), licenseKind(path, head))
}

internal fun groupedNotices(entries: List<NoticeEntry>): List<Pair<NoticeGroup, List<NoticeEntry>>> =
    NoticeGroup.entries.mapNotNull { group ->
        entries
            .filter { it.group == group }
            .sortedBy { it.title.lowercase() }
            .takeIf { it.isNotEmpty() }
            ?.let { group to it }
    }

private val displayNames =
    mapOf(
        "atkinsonhyperlegible" to "Atkinson Hyperlegible",
        "bitter" to "Bitter",
        "crimsonpro" to "Crimson Pro",
        "ebgaramond" to "EB Garamond",
        "inter" to "Inter",
        "lato" to "Lato",
        "literata" to "Literata",
        "opendyslexic" to "OpenDyslexic",
        "opensans" to "Open Sans",
        "ptserif" to "PT Serif",
        "sourceserif4" to "Source Serif 4",
        "spacegrotesk" to "Space Grotesk",
        "spacemono" to "Space Mono",
        "accessibledfa" to "Accessible-DfA",
        "iawriterduospace" to "iA Writer Duospace",
        "readium" to "Readium",
        "material-icons" to "Material Icons",
        "native-pages" to "PDFium, DjVuLibre and supporting libraries",
        "libmobi-notice" to "libmobi source notice",
    )

private val bareNames = setOf("license", "licence", "notice", "copying")
private val containerFolders = setOf("meta-inf", "assets", "licenses", "internal")
private val licenseSuffix =
    Regex(
        "-(OFL(-1\\.1)?|Apache(-2\\.0)?|BSD(-[23]-Clause)?|MIT|ISC|L?GPL(-[0-9.]+)?\\+?|MPL(-[0-9.]+)?)$",
        RegexOption.IGNORE_CASE,
    )

private fun noticeStem(path: String): String =
    path
        .substringAfterLast('/')
        .removeSuffix(".txt")
        .removeSuffix(".md")

internal fun noticeTitle(path: String): String {
    val stem = noticeStem(path)
    val name = stem.removePrefix("LICENSE-").removePrefix("NOTICE-").replace(licenseSuffix, "")
    return displayNames[stem.lowercase()]
        ?: folderTitle(path, stem).takeIf { stem.lowercase() in bareNames }
        ?: displayNames[name.lowercase()]
        ?: name.replace('-', ' ').ifBlank { stem }
}

// A library's own LICENSE or NOTICE file carries its name only in the folders above it.
private fun folderTitle(
    path: String,
    stem: String,
): String {
    val folders =
        path
            .split('/')
            .dropLast(1)
            .filter { it.isNotBlank() && it.lowercase() !in containerFolders }
    return when {
        folders.isEmpty() -> if (stem.startsWith("notice", ignoreCase = true)) "bundled notice" else "bundled license"
        else -> listOf(folders.first(), folders.last()).distinct().joinToString(" ")
    }
}

private val engineWords = listOf("readium", "pdfium", "djvu", "libmobi", "native-pages", "freetype", "libjpeg", "miniz")
private val libraryWords =
    listOf(
        "android",
        "kotlin",
        "okhttp",
        "okio",
        "coil",
        "dagger",
        "hilt",
        "jakarta",
        "javax",
        "jsoup",
        "re2j",
        "juniversalchardet",
        "material",
    )

/** Fonts win over engines, so the typefaces shipped inside Readium's styles are listed with the other fonts. */
internal fun noticeGroup(
    path: String,
    title: String = noticeTitle(path),
): NoticeGroup {
    val key = "$path $title".lowercase()
    val stem = noticeStem(path).lowercase()
    return when {
        stem.endsWith("-ofl") || stem.endsWith("-ofl-1.1") || "/fonts/" in key || "font" in stem -> NoticeGroup.Fonts
        engineWords.any { it in key } -> NoticeGroup.Engines
        // Java resources merged from library jars sit under META-INF or a top-level licenses folder.
        path.startsWith("META-INF/") || path.startsWith("licenses/") -> NoticeGroup.Libraries
        libraryWords.any { it in key } -> NoticeGroup.Libraries
        else -> NoticeGroup.Other
    }
}

private val namedKinds =
    listOf(
        "ofl" to LicenseKind.Ofl,
        "apache" to LicenseKind.Apache2,
        "bsd-3-clause" to LicenseKind.Bsd3,
        "bsd" to LicenseKind.Bsd,
        "mit" to LicenseKind.Mit,
        "isc" to LicenseKind.Isc,
        "lgpl-3.0" to LicenseKind.Lgpl3,
        "lgpl" to LicenseKind.Lgpl,
        "gpl-2.0+" to LicenseKind.Gpl2Plus,
        "gpl-2.0-or-later" to LicenseKind.Gpl2Plus,
        "gpl" to LicenseKind.Gpl,
        "mpl" to LicenseKind.Mpl,
    )

private val statedKinds =
    listOf(
        "mpl 1.1/gpl 2.0/lgpl 2.1" to LicenseKind.Multiple,
        "sil open font license" to LicenseKind.Ofl,
        "mozilla public license" to LicenseKind.Mpl,
        "lgpl-3.0" to LicenseKind.Lgpl3,
        "lesser general public license" to LicenseKind.Lgpl,
        "gpl-2.0-or-later" to LicenseKind.Gpl2Plus,
        "general public license" to LicenseKind.Gpl,
        "apache license" to LicenseKind.Apache2,
        "isc license" to LicenseKind.Isc,
        "mit license" to LicenseKind.Mit,
        "permission is hereby granted, free of charge" to LicenseKind.Mit,
    )

private const val BSD_GRANT = "redistribution and use in source and binary forms"
private val whitespace = Regex("\\s+")
private val nameSeparators = Regex("[_ ]")

/**
 * Name the license from the file name, falling back to the wording at the start of the text.
 * Null means neither says, and the tile then shows no label.
 */
internal fun licenseKind(
    path: String,
    head: String = "",
): LicenseKind? {
    val stem = noticeStem(path).lowercase().replace(nameSeparators, "-")
    // Dashes on both sides keep short names such as "mit" from matching inside a longer word.
    val name = "-$stem-"
    val text = head.lowercase().replace(whitespace, " ")
    return LicenseKind.Multiple.takeIf { stem == "native-pages" }
        ?: namedKinds.firstOrNull { (token, _) -> "-$token-" in name }?.second
        ?: statedKinds.firstOrNull { (phrase, _) -> phrase in text }?.second
        ?: bsdKind(text)
}

private fun bsdKind(text: String): LicenseKind? =
    when {
        BSD_GRANT !in text -> null
        "neither the name" in text -> LicenseKind.Bsd3
        else -> LicenseKind.Bsd
    }

private const val SINGLE_COLUMN_FONT_SCALE = 1.5f
private const val TILE_MIN_WIDTH_DP = 124f
private const val MAX_COLUMNS = 4
internal const val TILE_GAP_DP = 8f

/** Two tiles side by side on a phone, more on wide screens, and one when text is too large to share a row. */
internal fun noticeColumns(
    widthDp: Float,
    fontScale: Float,
): Int =
    if (fontScale >= SINGLE_COLUMN_FONT_SCALE) {
        1
    } else {
        ((widthDp + TILE_GAP_DP) / (TILE_MIN_WIDTH_DP + TILE_GAP_DP)).toInt().coerceIn(1, MAX_COLUMNS)
    }
