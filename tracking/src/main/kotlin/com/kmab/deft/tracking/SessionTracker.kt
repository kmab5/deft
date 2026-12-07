package com.kmab.deft.tracking

import com.kmab.deft.core.model.ReadingPosition
import com.kmab.deft.core.model.ReadingSession
import com.kmab.deft.core.model.TrackingPreferences
import java.time.Instant
import java.util.UUID

interface TrackingClock {
    fun elapsedMillis(): Long

    fun instant(): Instant

    fun zoneOffsetSeconds(): Int
}

enum class ReadingActivity { PAGE, SCROLL, SELECTION, ZOOM_PAN, RESUME }

/**
 * Deterministic session policy. Call serially with the timestamp of the original lifecycle/input
 * event, not the time its database write completes. Returned rows are cumulative, idempotent writes.
 * Checkpoints confirm only time through the last reading interaction when idle detection is enabled.
 * A clean exit confirms the short trailing dwell; an idle timeout retrospectively removes it.
 * Listening to read-aloud is reading: it holds the session open and confirms its time without counting pages.
 */
@Suppress("TooManyFunctions") // One serial policy owns every lifecycle, input and listening transition.
class SessionTracker(
    private val clock: TrackingClock,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private data class Context(
        val bookId: Long,
        val readThroughId: Long?,
        val browsing: Boolean,
        var idleMillis: Long?,
        var position: ReadingPosition,
        var minimumSessionSeconds: Int,
    )

    private data class OpenSession(
        val row: ReadingSession,
        val started: Long,
        var lastInteraction: Long,
        var checkpoint: Long,
        var end: ReadingPosition,
        var pages: Int = 0,
        var manualPositionDelta: Int = 0,
        var confirmedThrough: Long = started,
    ) {
        fun isIdle(
            elapsed: Long,
            timeout: Long?,
        ): Boolean = timeout != null && elapsed - lastInteraction >= timeout
    }

    private var context: Context? = null
    private var current: OpenSession? = null
    private var listening = false
    val active: Boolean get() = current != null
    val idle: Boolean get() = context != null && current == null
    val activeSeconds: Long
        get() = current?.let { (clock.elapsedMillis() - it.started).coerceAtLeast(0) / MILLIS_PER_SECOND } ?: 0
    val qualifiesActiveSession: Boolean
        get() =
            current?.let {
                activeSeconds >= it.row.minimumSessionSeconds && !isIdle(it)
            } == true
    val keepAwake: Boolean
        get() =
            context?.idleMillis != null || current?.let {
                listening || clock.elapsedMillis() - it.lastInteraction < OFF_AWAKE_MILLIS
            } == true

    @Suppress("LongParameterList") // The visibility event supplies the book, position and tracking preferences.
    fun show(
        bookId: Long,
        readThroughId: Long?,
        browsing: Boolean,
        position: ReadingPosition,
        idleMillis: Long?,
        minimumSessionSeconds: Int = TrackingPreferences.DEFAULT_MINIMUM_SESSION_SECONDS,
    ): List<ReadingSession> {
        require(idleMillis == null || idleMillis > 0)
        if (context?.bookId == bookId) return expire()
        val ended = hide()
        context = Context(bookId, readThroughId, browsing, idleMillis, position, minimumSessionSeconds)
        start()
        return ended
    }

    fun timeout(
        idleMillis: Long?,
        minimumSessionSeconds: Int? = null,
    ): List<ReadingSession> {
        require(idleMillis == null || idleMillis > 0)
        if (context?.idleMillis == null) current?.confirmedThrough = clock.elapsedMillis()
        context?.idleMillis = idleMillis
        if (minimumSessionSeconds != null) context?.minimumSessionSeconds = minimumSessionSeconds
        return expire()
    }

    fun position(position: ReadingPosition) {
        context?.position = position
        current?.end = position
    }

    fun interact(
        position: ReadingPosition,
        activity: ReadingActivity,
    ): List<ReadingSession> {
        if (context == null) return emptyList()
        val ended = expire()
        val previousPosition = current?.end?.position
        position(position)
        if (current == null) start()
        current?.let {
            it.lastInteraction = clock.elapsedMillis()
            if (activity == ReadingActivity.PAGE || activity == ReadingActivity.SCROLL) {
                it.pages++
                val nextPosition = position.position
                if (previousPosition != null && nextPosition != null) {
                    it.manualPositionDelta += nextPosition - previousPosition
                }
            }
        }
        return ended + checkpoint()
    }

    /**
     * Audible read-aloud keeps the open session alive for as long as it is speaking. Its time counts as
     * reading, but it turns no pages and adds no manual distance. Idle detection restarts when speech stops.
     */
    fun listening(speaking: Boolean): List<ReadingSession> {
        if (speaking == listening) return emptyList()
        val ended = if (speaking) expire() else emptyList()
        listening = speaking
        if (speaking && context != null && current == null) start()
        current?.lastInteraction = clock.elapsedMillis()
        return ended
    }

    fun tick(): List<ReadingSession> = expire().ifEmpty { checkpoint() }

    fun hide(): List<ReadingSession> {
        val expired = expire()
        val remaining = current?.let { listOf(snapshot(it, clock.elapsedMillis(), finalized = true)) }.orEmpty()
        current = null
        context = null
        return expired + remaining
    }

    private fun start() {
        val book = context ?: return
        val now = clock.elapsedMillis()
        val instant = clock.instant()
        current =
            OpenSession(
                row =
                    ReadingSession(
                        id = newId(),
                        bookId = book.bookId,
                        readThroughId = book.readThroughId,
                        startedAt = instant,
                        endedAt = instant,
                        activeSeconds = 0,
                        startLocator = book.position.locatorJson,
                        startProgression = book.position.totalProgression,
                        startPosition = book.position.position,
                        browsing = book.browsing,
                        zoneOffsetSeconds = clock.zoneOffsetSeconds(),
                        minimumSessionSeconds = book.minimumSessionSeconds,
                    ),
                started = now,
                lastInteraction = now,
                checkpoint = now,
                end = book.position,
            )
    }

    private fun expire(): List<ReadingSession> {
        val session = current
        if (session == null || !isIdle(session)) return emptyList()
        current = null
        return listOf(snapshot(session, session.lastInteraction, finalized = true))
    }

    private fun isIdle(session: OpenSession): Boolean =
        !listening && session.isIdle(clock.elapsedMillis(), context?.idleMillis)

    private fun checkpoint(): List<ReadingSession> {
        val session = current
        val now = clock.elapsedMillis()
        if (session == null || now - session.checkpoint < CHECKPOINT_MILLIS) return emptyList()
        session.checkpoint = now
        val confirmed = if (context?.idleMillis == null || listening) now else session.lastInteraction
        session.confirmedThrough = maxOf(session.confirmedThrough, confirmed)
        return listOf(snapshot(session, confirmed, finalized = false))
    }

    private fun snapshot(
        session: OpenSession,
        through: Long,
        finalized: Boolean,
    ): ReadingSession {
        val duration = (maxOf(through, session.confirmedThrough) - session.started).coerceAtLeast(0)
        return session.row.copy(
            endedAt = session.row.startedAt.plusMillis(duration),
            activeSeconds = duration / MILLIS_PER_SECOND,
            endLocator = session.end.locatorJson,
            endProgression = session.end.totalProgression,
            endPosition = session.end.position,
            pagesTurned = session.pages,
            manualPositionDelta = session.manualPositionDelta,
            finalized = finalized,
        )
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1000L
        const val CHECKPOINT_MILLIS = 30_000L
        const val OFF_AWAKE_MILLIS = 900_000L
    }
}
