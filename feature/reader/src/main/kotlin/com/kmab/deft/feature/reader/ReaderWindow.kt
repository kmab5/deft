package com.kmab.deft.feature.reader

import android.view.KeyEvent
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kmab.deft.core.model.ReaderPreferences

internal class ReaderWindow(
    private val window: Window,
) {
    private val originalBrightness = window.attributes.screenBrightness
    private val originalKeepAwake = window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0

    private val bars = WindowCompat.getInsetsController(window, window.decorView)
    private val barTypes = WindowInsetsCompat.Type.systemBars()
    private var barsVisible: Boolean? = null
    private val controlListener =
        WindowInsetsControllerCompat.OnControllableInsetsChangedListener { _, types ->
            restoreBars(types and barTypes)
        }

    private val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused -> if (focused) restoreBars() }

    init {
        window.decorView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        bars.addOnControllableInsetsChangedListener(controlListener)
    }

    fun showChrome(
        chrome: Boolean,
        fullScreen: Boolean,
        dark: Boolean,
    ) {
        bars.isAppearanceLightStatusBars = !dark
        bars.isAppearanceLightNavigationBars = !dark
        val visible = chrome || !fullScreen
        if (visible != barsVisible) {
            barsVisible = visible
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            restoreBars()
        }
    }

    // A sheet, IME or focus change can temporarily take control of the status bar away from the activity.
    private fun restoreBars(types: Int = barTypes) {
        val visible = barsVisible ?: return
        if (types != 0) {
            if (visible) bars.show(types) else bars.hide(types)
        }
    }

    fun release() {
        bars.removeOnControllableInsetsChangedListener(controlListener)
        window.decorView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
    }

    fun apply(preferences: ReaderPreferences) {
        window.attributes =
            window.attributes.apply {
                screenBrightness =
                    if (preferences.useSystemBrightness) {
                        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    } else {
                        preferences.brightness
                    }
            }
        if (preferences.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun restore() {
        window.attributes = window.attributes.apply { screenBrightness = originalBrightness }
        if (originalKeepAwake) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

internal class ReaderVolumeKeys(
    private val tick: () -> Unit = {},
) {
    private val held = mutableSetOf<Int>()

    fun handle(
        event: KeyEvent,
        enabled: Boolean,
        turn: (Boolean) -> Unit,
    ): Boolean {
        val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!volume || !enabled && event.keyCode !in held) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            held += event.keyCode
            if (event.repeatCount == 0) {
                turn(event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
                tick()
            }
        } else if (event.action == KeyEvent.ACTION_UP) {
            held -= event.keyCode
        }
        return true
    }

    fun reset() {
        held.clear()
    }
}
