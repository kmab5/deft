package com.kmab.deft.core.database

import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedPreferences
import org.json.JSONException
import org.json.JSONObject

fun FixedPreferences.toJson(): JSONObject =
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

fun fixedPreferences(json: String?): FixedPreferences? {
    if (json == null) return null
    return try {
        val value = JSONObject(json)
        FixedPreferences(
            value.getBoolean("continuous"),
            FixedFit.valueOf(value.getString("fit")),
            value.getBoolean("inverted"),
            value.getBoolean("crop"),
            value.getBoolean("rtl"),
            horizontal = value.optionalBoolean("horizontal", false),
            animateScroll = value.optionalBoolean("animateScroll", true),
            lineSweep = value.optionalBoolean("lineSweep", false),
            sweepSeconds =
                if (value.has("sweepSeconds")) {
                    value.getInt("sweepSeconds").also { require(it in FixedPreferences.SWEEP_SECONDS_RANGE) }
                } else {
                    FixedPreferences.DEFAULT_SWEEP_SECONDS
                },
        )
    } catch (_: JSONException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun JSONObject.optionalBoolean(
    key: String,
    fallback: Boolean,
) = if (has(key)) getBoolean(key) else fallback
