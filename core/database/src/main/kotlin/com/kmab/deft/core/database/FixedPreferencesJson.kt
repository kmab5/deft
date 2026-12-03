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
        )
    } catch (_: JSONException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
