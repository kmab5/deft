package com.kmab.deft.feature.reader

import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import kotlin.math.abs

private const val INTERACTION_INTERVAL_MS = 1000L

/** Decide whether this entire contact pans or turns from where it began. */
internal class FixedPageGestures(
    private val view: FixedPageCanvas,
) {
    private var leftEdge = false
    private var rightEdge = false
    private var beganTurn: Boolean? = null
    private var pinched = false
    private var velocity = 0f
    private var lastInteraction = 0L
    private var focusX = 0f
    private var focusY = 0f
    private val scale =
        ScaleGestureDetector(
            view.context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    pinched = true
                    view.stopMotion()
                    focusX = detector.focusX
                    focusY = detector.focusY
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    view.zoom(detector.scaleFactor, focusX, focusY)
                    // A two-finger translation is inspection even at a page boundary.
                    view.camera.move(focusX - detector.focusX, focusY - detector.focusY)
                    focusX = detector.focusX
                    focusY = detector.focusY
                    return true
                }
            },
        ).apply { isQuickScaleEnabled = false }
    private val gestures =
        GestureDetector(
            view.context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    view.tap(e.x, e.y)
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (view.pickPoint != null) return false
                    val current = view.camera.position.zoom
                    view.zoom(if (current > 1f) 1f / current else 2f, e.x, e.y)
                    return true
                }

                override fun onScroll(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    distanceX: Float,
                    distanceY: Float,
                ): Boolean {
                    if (pinched || view.pickPoint != null) return true
                    if (beganTurn == null) {
                        beganTurn = !view.camera.prefs.continuous && abs(distanceX) > abs(distanceY) &&
                            if (distanceX > 0) rightEdge else leftEdge
                    }
                    if (beganTurn == true) view.trackDrag(-distanceX) else view.pan(distanceX, distanceY)
                    return true
                }

                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float,
                ): Boolean {
                    if (!pinched && view.pickPoint == null) {
                        velocity = velocityX
                        val horizontal = abs(velocityX) > abs(velocityY)
                        if (view.camera.prefs.continuous && horizontal == view.camera.stripHorizontal) {
                            view.startFling(-(if (horizontal) velocityX else velocityY).toInt())
                        }
                    }
                    return true
                }
            },
        )

    fun touch(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            view.stopMotion()
            beganTurn = null
            pinched = false
            velocity = 0f
            leftEdge = view.camera.atHorizontalEdge(-1)
            rightEdge = view.camera.atHorizontalEdge(1)
            view.interaction()
            lastInteraction = event.eventTime
        } else if (event.eventTime - lastInteraction > INTERACTION_INTERVAL_MS) {
            view.interaction()
            lastInteraction = event.eventTime
        }
        scale.onTouchEvent(event)
        gestures.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            view.releaseDrag(velocity, pinched || event.actionMasked == MotionEvent.ACTION_CANCEL)
        }
        return true
    }
}
