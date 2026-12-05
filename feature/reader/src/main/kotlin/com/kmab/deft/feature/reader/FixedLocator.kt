package com.kmab.deft.feature.reader

import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.ReadingPosition
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

/** Physical pages survive changes to display labels, cropping, fit, direction and device size. */
internal object FixedLocator {
    private const val PAGE_CENTER = 0.5

    fun position(json: String?): FixedPosition? {
        return try {
            val locator = JSONObject(json.orEmpty())
            val locations = locator.getJSONObject("locations")
            val page = locations.getInt("page")
            if (page < 1 || locator.getString("href") != "page/$page") return null
            FixedPosition(
                page - 1,
                locations.optDouble("zoom", 1.0).toFloat(),
                locations.optDouble("x", PAGE_CENTER).toFloat(),
                locations.optDouble("y", PAGE_CENTER).toFloat(),
            )
        } catch (_: JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun reading(
        position: FixedPosition,
        count: Int,
    ): ReadingPosition {
        require(position.page in 0 until count)
        val physical = position.page + 1
        val location =
            JSONObject()
                .put("page", physical)
                .put("zoom", position.zoom.toDouble())
                .put("x", position.centerX.toDouble())
                .put("y", position.centerY.toDouble())
        return ReadingPosition(
            JSONObject().put("href", "page/$physical").put("locations", location).toString(),
            physical.toDouble() / count,
            physical,
        )
    }

    fun note(
        page: Int,
        x: Float?,
        y: Float?,
    ): String {
        require(page >= 0)
        require((x == null && y == null) || (x != null && y != null && x in 0f..1f && y in 0f..1f))
        val physical = page + 1
        val locations = JSONObject().put("page", physical)
        if (x != null && y != null) locations.put("x", x.toDouble()).put("y", y.toDouble())
        return JSONObject()
            .put("href", "page/$physical")
            .put("locations", locations)
            .put("noteId", UUID.randomUUID().toString())
            .toString()
    }
}
