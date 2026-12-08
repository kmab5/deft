package com.kmab.deft.core.datastore

import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.core.model.FixedStart
import com.kmab.deft.core.model.LayoutKind
import com.kmab.deft.core.model.PageAnimation
import com.kmab.deft.core.model.ReaderAlignment
import com.kmab.deft.core.model.ReaderMargins
import com.kmab.deft.core.model.ReaderOrientation
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.core.model.ReaderTheme
import com.kmab.deft.core.model.ReaderThemes
import com.kmab.deft.core.model.TxtOptions
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal object ReaderSettingsCodec {
    fun decode(raw: String?): ReaderPreferences =
        try {
            val json = JSONObject(raw ?: "{}")
            val defaults = ReaderPreferences()
            ReaderPreferences(
                fontFamily = json.optString("fontFamily", defaults.fontFamily),
                fontSize = json.optDouble("fontSize", defaults.fontSize),
                lineHeight = json.optDouble("lineHeight", defaults.lineHeight),
                margins = ReaderMargins.entries.find { it.name == json.optString("margins") } ?: defaults.margins,
                alignment =
                    ReaderAlignment.entries.find { it.name == json.optString("alignment") } ?: defaults.alignment,
                hyphenation = json.optBoolean("hyphenation", defaults.hyphenation),
                themeId = json.optString("themeId", defaults.themeId),
                followSystem = json.optBoolean("followSystem", defaults.followSystem),
                lightThemeId = json.optString("lightThemeId", defaults.lightThemeId),
                darkThemeId = json.optString("darkThemeId", defaults.darkThemeId),
                brightness = json.optDouble("brightness", defaults.brightness.toDouble()).toFloat(),
                useSystemBrightness = json.optBoolean("useSystemBrightness", defaults.useSystemBrightness),
                scroll = json.optBoolean("scroll", defaults.scroll),
                pageAnimation =
                    PageAnimation.entries.find { it.name == json.optString("pageAnimation") } ?: defaults.pageAnimation,
                showStatusLine = json.optBoolean("showStatusLine", defaults.showStatusLine),
                volumeKeys = json.optBoolean("volumeKeys", defaults.volumeKeys),
                keepScreenOn = json.optBoolean("keepScreenOn", defaults.keepScreenOn),
                openLastBook = json.optBoolean("openLastBook", defaults.openLastBook),
                showPageNumber = json.optBoolean("showPageNumber", defaults.showPageNumber),
                fullScreen = json.optBoolean("fullScreen", defaults.fullScreen),
                tapToTurn = json.optBoolean("tapToTurn", defaults.tapToTurn),
                autoScrollEnabled = json.optBoolean("autoScrollEnabled", defaults.autoScrollEnabled),
                autoScrollMeasured = json.optBoolean("autoScrollMeasured", defaults.autoScrollMeasured),
                autoScrollSeconds = json.optInt("autoScrollSeconds", defaults.autoScrollSeconds),
                reflowDefaults = reflowStarts(json.optJSONObject("reflowDefaults")),
                txtDefaults =
                    TxtOptions(
                        json.optString("txtEncoding").takeIf { it in TxtOptions.encodings },
                        json.optBoolean("txtJoinWrappedLines"),
                    ),
                fixedDefaults = fixedStarts(json.optJSONObject("fixedDefaults")),
                orientation =
                    ReaderOrientation.entries.find { it.name == json.optString("orientation") }
                        ?: defaults.orientation,
                readAloud = json.optBoolean("readAloud", defaults.readAloud),
            ).normalized()
        } catch (_: JSONException) {
            ReaderPreferences()
        }

    fun encode(value: ReaderPreferences): String =
        JSONObject()
            .apply {
                put("fontFamily", value.fontFamily)
                put("fontSize", value.fontSize)
                put("lineHeight", value.lineHeight)
                put("margins", value.margins.name)
                put("alignment", value.alignment.name)
                put("hyphenation", value.hyphenation)
                put("themeId", value.themeId)
                put("followSystem", value.followSystem)
                put("lightThemeId", value.lightThemeId)
                put("darkThemeId", value.darkThemeId)
                put("brightness", value.brightness.toDouble())
                put("useSystemBrightness", value.useSystemBrightness)
                put("scroll", value.scroll)
                put("pageAnimation", value.pageAnimation.name)
                put("showStatusLine", value.showStatusLine)
                put("volumeKeys", value.volumeKeys)
                put("keepScreenOn", value.keepScreenOn)
                put("openLastBook", value.openLastBook)
                put("showPageNumber", value.showPageNumber)
                put("fullScreen", value.fullScreen)
                put("tapToTurn", value.tapToTurn)
                put("autoScrollEnabled", value.autoScrollEnabled)
                put("autoScrollMeasured", value.autoScrollMeasured)
                put("autoScrollSeconds", value.autoScrollSeconds)
                put("orientation", value.orientation.name)
                put("readAloud", value.readAloud)
                put("txtEncoding", value.txtDefaults.encoding)
                put("txtJoinWrappedLines", value.txtDefaults.joinWrappedLines)
                put("reflowDefaults", JSONObject(value.reflowDefaults.mapKeys { it.key.name }))
                put(
                    "fixedDefaults",
                    JSONObject().apply {
                        value.fixedDefaults.forEach { (format, start) ->
                            put(format.name, start.toJson())
                        }
                    },
                )
            }.toString()

    private fun FixedStart.toJson() =
        JSONObject()
            .put("continuous", continuous)
            .put("fit", fit.name)
            .put("inverted", inverted)
            .put("crop", crop)
            .put("rtl", rtl)
            .put("horizontal", horizontal)
            .put("animateScroll", animateScroll)
            .put("lineSweep", lineSweep)
            .put("sweepSeconds", sweepSeconds)

    private fun reflowStarts(settings: JSONObject?): Map<BookFormat, Boolean> =
        buildMap {
            for (format in BookFormat.entries.filter { it.layout == LayoutKind.REFLOWABLE }) {
                (settings?.opt(format.name) as? Boolean)?.let { put(format, it) }
            }
        }

    private fun fixedStarts(settings: JSONObject?): Map<BookFormat, FixedStart> =
        buildMap {
            for (format in BookFormat.entries.filter { it.layout == LayoutKind.FIXED }) {
                val value = settings?.optJSONObject(format.name) ?: continue
                val fit = FixedFit.entries.find { it.name == value.optString("fit") }
                val continuous = value.opt("continuous") as? Boolean
                if (continuous != null && fit != null) {
                    put(
                        format,
                        FixedStart(
                            continuous,
                            fit,
                            inverted = value.optBoolean("inverted"),
                            crop = value.optBoolean("crop"),
                            rtl = value.opt("rtl") as? Boolean,
                            horizontal = value.optBoolean("horizontal"),
                            animateScroll = value.optBoolean("animateScroll", true),
                            lineSweep = value.optBoolean("lineSweep"),
                            sweepSeconds =
                                value
                                    .optInt("sweepSeconds", FixedPreferences.DEFAULT_SWEEP_SECONDS)
                                    .coerceIn(FixedPreferences.SWEEP_SECONDS_RANGE),
                        ),
                    )
                }
            }
        }

    fun themes(raw: String?): List<ReaderTheme> =
        try {
            val entries = JSONArray(raw ?: "[]")
            buildList {
                for (index in 0 until minOf(entries.length(), MAX_THEMES)) {
                    val json = entries.optJSONObject(index) ?: continue
                    val theme =
                        ReaderTheme(
                            json.optString("id"),
                            json.optString("name"),
                            json.optString("background"),
                            json.optString("text"),
                            json.optString("accent"),
                        )
                    if (ReaderThemes.validationError(theme) == null && none { it.id == theme.id }) add(theme)
                }
            }
        } catch (_: JSONException) {
            emptyList()
        }

    fun encodeThemes(themes: List<ReaderTheme>): String =
        JSONArray()
            .apply {
                themes.forEach { theme ->
                    put(
                        JSONObject()
                            .put("id", theme.id)
                            .put("name", theme.name)
                            .put("background", theme.background)
                            .put("text", theme.text)
                            .put("accent", theme.accent),
                    )
                }
            }.toString()

    private const val MAX_THEMES = 32
}
