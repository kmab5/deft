package com.kmab.deft.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToLong

/** A custom interval covers one viewport. A measured interval covers one publication position. */
internal data class AutoScrollPace(
    val seconds: Double,
    val measured: Boolean = false,
) {
    fun pageMillis(
        positions: Int,
        pages: Int,
    ): Long {
        val units = if (measured && positions > 0 && pages > 0) positions.toDouble() / pages else 1.0
        return (seconds * units * MILLIS_PER_SECOND).roundToLong().coerceAtLeast(1L)
    }
}

private const val MILLIS_PER_SECOND = 1_000

/** A temporary overlay keeps the chosen pace. Explicit stops, idle and lifecycle exits discard it. */
internal class ReaderAutoPlayback(
    private val start: (AutoScrollPace, Int) -> Unit,
    private val pause: () -> Unit,
) {
    private var pace by mutableStateOf<AutoScrollPace?>(null)
    private var allowed = false
    private var touching = false
    private var running = false
    private var token = 0
    val requested: Boolean get() = pace != null

    fun request(value: AutoScrollPace) {
        stop()
        pace = value
        reconcile()
    }

    fun visible(value: Boolean) {
        allowed = value
        reconcile()
    }

    fun touch(down: Boolean) {
        touching = down
        reconcile()
    }

    fun stop() {
        pace = null
        reconcile()
    }

    fun ended(generation: Int) {
        if (running && generation == token) {
            running = false
            pace = null
        }
    }

    private fun reconcile() {
        val next = pace
        if (allowed && !touching && next != null) {
            if (!running) {
                running = true
                start(next, ++token)
            }
        } else if (running) {
            running = false
            pause()
        }
    }
}
