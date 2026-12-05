package com.kmab.deft.core.model

enum class FixedFit { PAGE, WIDTH, HEIGHT }

enum class FixedMotion { TURN, AUTO, INSPECT, JUMP, RESTORE, FAILED }

/** Page is zero-based. Centers are fractions of the uncropped, upright physical page. */
data class FixedPosition(
    val page: Int = 0,
    val zoom: Float = 1f,
    val centerX: Float = .5f,
    val centerY: Float = .5f,
) {
    init {
        require(page >= 0 && zoom.isFinite() && zoom > 0f)
        require(centerX in 0f..1f && centerY in 0f..1f)
    }
}

/** Opening mode and fit applied only when a fixed-layout book first acquires its view settings. */
data class FixedStart(
    val continuous: Boolean,
    val fit: FixedFit,
)

fun ReaderPreferences.fixedStart(
    format: BookFormat,
    comicRtl: Boolean,
): FixedPreferences {
    val defaults = FixedPreferences.defaults(format, comicRtl)
    val choice = fixedDefaults[format] ?: return defaults
    return defaults.copy(continuous = choice.continuous, fit = choice.fit)
}

data class FixedPreferences(
    val continuous: Boolean,
    val fit: FixedFit,
    val inverted: Boolean = false,
    val crop: Boolean = false,
    val rtl: Boolean = false,
    val horizontal: Boolean = false,
    val animateScroll: Boolean = true,
    val lineSweep: Boolean = false,
    val sweepSeconds: Int = DEFAULT_SWEEP_SECONDS,
) {
    companion object {
        const val DEFAULT_SWEEP_SECONDS = 12
        val SWEEP_SECONDS_RANGE = 1..3600

        fun defaults(
            format: BookFormat,
            comicRtl: Boolean,
        ): FixedPreferences =
            if (format == BookFormat.CBZ) {
                FixedPreferences(false, FixedFit.PAGE, rtl = comicRtl)
            } else {
                FixedPreferences(true, FixedFit.WIDTH)
            }
    }
}
