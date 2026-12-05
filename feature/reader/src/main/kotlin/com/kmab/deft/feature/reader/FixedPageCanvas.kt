package com.kmab.deft.feature.reader

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import com.kmab.deft.core.model.FixedMotion
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.core.model.HighlightColor
import com.kmab.deft.format.fixed.PageSource
import kotlin.math.abs

private const val PAGE_GAP_DP = 3f
private const val PAPER_SURROUND = 0xFF585858.toInt()
private val pinColors = HighlightColor.entries.associateWith { Color.parseColor(highlightHex(it) ?: "#9867c5") }
private const val PIN_RADIUS_DP = 7f
private const val PIN_HIT_RADIUS_DP = 24f
private const val PIN_CORE_FRACTION = .65f
private const val COMMIT_VELOCITY_DP = 700
private const val TURN_DURATION_MS = 160L
private const val EDGE_TAP_FRACTION = .35f
private const val MAX_FLING_PX = 100_000

// Android drawing and input callbacks act on the same camera and frame cache.
@Suppress("TooManyFunctions")
internal class FixedPageCanvas(
    context: Context,
    source: PageSource,
    initial: FixedPosition,
    prefs: FixedPreferences,
) : View(context) {
    private val images = FixedPageImages(source, changed = ::invalidate)
    private val tiles = FixedPageTiles(images)
    val camera =
        FixedViewport(
            source.pageCount,
            prefs,
            initial,
            images::dimensions,
            resources.displayMetrics.density * PAGE_GAP_DP,
        )
    var changed: (FixedPosition, FixedMotion, Boolean, String?) -> Unit = { _, _, _, _ -> }
    var loading: (Int) -> Unit = {}
    var interaction: () -> Unit = {}
    var playbackTouch: (Boolean) -> Unit = {}
    var toggleChrome: () -> Unit = {}
    var pickPoint: ((Int, Float, Float) -> Unit)? = null
    var edgeTaps = true
    private val gestures = FixedPageGestures(this)
    private val fling = OverScroller(context)
    private var lastFling = 0
    private var drag = 0f
    private var settle: ValueAnimator? = null
    private var motion = FixedMotion.RESTORE
    private var delivered: FixedPosition? = null
    private var lastError = false
    private var pendingPage: Int? = null
    private var visible = linkedMapOf<Int, RectF>()
    private val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val drawnPins = mutableListOf<DrawnPagePin>()
    var openPins: (List<Long>) -> Unit = {}
    var pagePins: Map<Int, List<FixedReaderEntry>> = emptyMap()
        set(value) {
            if (field !== value) {
                field = value
                invalidate()
            }
        }
    var pin: FixedReaderEntry? = null
        set(value) {
            if (field != value) {
                field = value
                camera.focusPin = value
                invalidate()
            }
        }

    init {
        isFocusable = true
        contentDescription = "Book page"
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        camera.width = w
        camera.height = h
        if (oldw > 0 && oldh > 0) motion = FixedMotion.INSPECT
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(if (camera.prefs.inverted) Color.BLACK else PAPER_SURROUND)
        val page = camera.position.page
        if (images.dimensions(page) != null) camera.constrain()
        val rect = camera.currentRect()
        val shift = if (camera.prefs.animateScroll) drag else 0f
        rect.offset(shift, 0f)
        visible = linkedMapOf()
        drawnPins.clear()

        visible[page] = rect
        if (camera.prefs.continuous) {
            camera.addAdjacent(visible, rect, -1)
            camera.addAdjacent(visible, rect, 1)
        } else if (shift != 0f) {
            val dir = if (shift < 0) 1 else -1
            val next = page + readingDirection(dir)
            if (next in 0 until camera.count) {
                val e = camera.extent(next)
                val offset = width * dir + shift
                val left =
                    if (e.width <=
                        width
                    ) {
                        (width - e.width) / 2f
                    } else if (camera.prefs.rtl) {
                        width - e.width
                    } else {
                        0f
                    }
                val top = ((height - e.height) / 2f).coerceAtLeast(0f)
                visible[next] = RectF(left + offset, top, left + offset + e.width, top + e.height)
            }
        }
        tiles.drawFrame(canvas, visible, { camera.dims(it).crop }, camera.prefs.inverted)
        visible.forEach { (index, bounds) -> drawPin(canvas, index, bounds) }
        deliver()
    }

    private fun drawPin(
        canvas: Canvas,
        page: Int,
        rect: RectF,
    ) {
        if (images.preview(page) == null) return
        val crop = camera.dims(page).crop
        val radius = resources.displayMetrics.density * PIN_RADIUS_DP
        for (note in pagePins[page].orEmpty()) {
            val marker = note.projectPin(crop, rect)
            if (marker == null || marker.x !in 0f..width.toFloat() || marker.y !in 0f..height.toFloat()) continue
            drawnPins.add(marker)
            pinPaint.color = Color.WHITE
            canvas.drawCircle(marker.x, marker.y, radius, pinPaint)
            pinPaint.color = pinColors.getValue(note.color)
            canvas.drawCircle(marker.x, marker.y, radius * PIN_CORE_FRACTION, pinPaint)
        }
    }

    private fun deliver() {
        val pos = camera.position
        val preview = images.preview(pos.page)
        val failed = images.failed(pos.page)
        val waiting = preview == null && !failed
        if (waiting) {
            if (pendingPage != pos.page) loading(pos.page)
            pendingPage = pos.page
            return
        }
        val unchanged = delivered == pos && lastError == failed
        if (unchanged && pendingPage == null) return
        pendingPage = null
        val reason = if (failed) FixedMotion.FAILED else motion
        delivered = pos
        lastError = failed
        motion = FixedMotion.INSPECT
        changed(pos, reason, failed, preview?.label)
    }

    fun retry() = images.retry(camera.position.page)

    fun adjust(
        preferences: FixedPreferences,
        resetZoom: Boolean,
    ) {
        stopMotion()
        camera.prefs = preferences
        camera.set(if (resetZoom) camera.position.copy(zoom = 1f) else camera.position)
        motion = FixedMotion.INSPECT
        invalidate()
    }

    fun jump(
        position: FixedPosition,
        reason: FixedMotion,
    ) {
        stopMotion()
        camera.set(position)
        motion = reason
        invalidate()
    }

    fun advanceAutomatically(
        distance: Float,
        sweep: Float = 0f,
        seconds: Int = 1,
    ): Boolean {
        if (settle?.isStarted == true) return true
        val advanced =
            if (camera.canSweep()) {
                camera.advanceSweep(sweep, seconds) { next ->
                    if (camera.prefs.continuous) {
                        camera.set(next)
                    } else {
                        settlePage(-width.toFloat() * readingDirection(1), next, FixedMotion.AUTO)
                    }
                }
            } else if (!camera.prefs.continuous) {
                turn(1, FixedMotion.AUTO)
            } else {
                camera.advanceAutomatically(distance)
            }
        if (advanced) {
            motion = FixedMotion.AUTO
            invalidate()
        }
        return advanced
    }

    fun turn(step: Int): Boolean = turn(step, FixedMotion.TURN)

    private fun turn(
        step: Int,
        reason: FixedMotion,
    ): Boolean {
        settle?.takeIf { it.isStarted }?.end()
        val target = camera.position.page + step
        if (target !in 0 until camera.count) return false
        val destination = camera.target(target)
        if (camera.prefs.continuous || abs(step) != 1) {
            jump(destination, reason)
        } else {
            settlePage(-width.toFloat() * readingDirection(step), destination, reason)
        }
        return true
    }

    fun pan(
        dx: Float,
        dy: Float,
    ) {
        val previous = camera.position.page
        camera.move(dx, dy)
        if (camera.position.page != previous) motion = FixedMotion.TURN
        invalidate()
    }

    fun zoom(
        scale: Float,
        x: Float,
        y: Float,
    ) {
        camera.zoom(scale, x, y)
        motion = FixedMotion.INSPECT
        invalidate()
    }

    fun trackDrag(delta: Float) {
        val shift = (drag + delta).coerceIn(-width.toFloat(), width.toFloat())
        val dir = if (shift < 0f) 1 else -1
        drag = if (camera.position.page + readingDirection(dir) in 0 until camera.count) shift else 0f
        invalidate()
    }

    fun releaseDrag(
        velocity: Float,
        cancelled: Boolean,
    ) {
        if (drag == 0f) return
        val dir = if (drag < 0) 1 else -1
        val flick = velocity * dir < -COMMIT_VELOCITY_DP * resources.displayMetrics.density
        val commit = !cancelled && (abs(drag) >= width / 2f || flick)
        val target = if (commit) -width.toFloat() * dir else 0f
        val destination = if (commit) camera.target(camera.position.page + readingDirection(dir)) else null
        settlePage(target, destination, FixedMotion.TURN)
    }

    private fun settlePage(
        target: Float,
        destination: FixedPosition?,
        reason: FixedMotion,
    ) {
        fun finish() {
            drag = 0f
            if (destination != null) {
                camera.set(destination)
                motion = reason
            }
            invalidate()
        }
        if (!camera.prefs.animateScroll || width == 0 || !ValueAnimator.areAnimatorsEnabled()) {
            finish()
            return
        }
        settle =
            ValueAnimator.ofFloat(drag, target).apply {
                duration = TURN_DURATION_MS
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    drag = it.animatedValue as Float
                    if (it.animatedFraction >= 1f) finish() else invalidate()
                }
                start()
            }
    }

    fun tap(
        x: Float,
        y: Float,
    ) {
        val atEdge = x < width * EDGE_TAP_FRACTION || x > width * (1f - EDGE_TAP_FRACTION)
        val pick = pickPoint
        if (pick != null) {
            val entry = visible.entries.firstOrNull { it.value.contains(x, y) && !images.failed(it.key) } ?: return
            val crop = camera.dims(entry.key).crop
            pick(
                entry.key,
                crop.originalX((x - entry.value.left) / entry.value.width()),
                crop.originalY((y - entry.value.top) / entry.value.height()),
            )
            return
        }
        val hits = hitPagePins(drawnPins, x, y, resources.displayMetrics.density * PIN_HIT_RADIUS_DP)
        if (hits.isNotEmpty()) {
            openPins(hits)
        } else if (!camera.prefs.continuous && edgeTaps && atEdge) {
            turn(readingDirection(if (x < width / 2f) -1 else 1))
        } else {
            performClick()
        }
    }

    private fun readingDirection(direction: Int) = if (camera.prefs.rtl) -direction else direction

    override fun performClick(): Boolean {
        super.performClick()
        toggleChrome()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> playbackTouch(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> playbackTouch(false)
        }
        return gestures.touch(event)
    }

    val manualMotionInProgress: Boolean get() = !fling.isFinished || settle?.isStarted == true || drag != 0f

    fun stopMotion() {
        fling.forceFinished(true)
        settle?.cancel()
        drag = 0f
        invalidate()
    }

    fun startFling(velocity: Int) {
        lastFling = 0
        fling.fling(0, 0, 0, velocity, 0, 0, -MAX_FLING_PX, MAX_FLING_PX)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (fling.computeScrollOffset()) {
            val delta = (fling.currY - lastFling).toFloat()
            if (camera.stripHorizontal) pan(delta, 0f) else pan(0f, delta)
            lastFling = fling.currY
            postInvalidateOnAnimation()
        }
    }

    fun release() {
        stopMotion()
        images.close()
    }
}
