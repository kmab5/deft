package com.kmab.deft.feature.reader

import android.animation.ValueAnimator
import android.graphics.Color
import android.view.ActionMode
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.kmab.deft.core.database.entity.HighlightEntity
import com.kmab.deft.core.designsystem.DeftHaptic
import com.kmab.deft.core.designsystem.performDeftHaptic
import com.kmab.deft.core.model.PageAnimation
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.core.model.ReaderTheme
import com.kmab.deft.format.readium.ContinuousReaderResources
import com.kmab.deft.format.readium.continuousReaderStyles
import com.kmab.deft.format.readium.localPublicationUrl
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import org.json.JSONTokener
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import kotlin.coroutines.resume

/** A vertical viewport over isolated, virtualized chapter documents with original publication locators. */
@Suppress("TooManyFunctions") // The host exposes commands and lifecycle operations for one WebView.
internal class ContinuousReaderView(
    private val activity: FragmentActivity,
    private val session: ReaderSession,
    preferences: ReaderPreferences,
    theme: ReaderTheme,
    initialLocator: Locator?,
    private val callbacks: ContinuousReaderCallbacks,
) {
    private var annotations = emptyList<HighlightEntity>()
    private var ready = false
    private var destroyed = false
    private val positionCounts by lazy {
        JSONObject(session.positions.groupingBy { it.href.toString().substringBefore('#') }.eachCount())
    }
    private var css = continuousReaderStyles(preferences, theme, session.fonts)
    private var target = initialLocator
    private var targetSearch = false
    private var awaitingRestore = initialLocator
    private var animate = preferences.pageAnimation == PageAnimation.SLIDE
    private val selectionFeedback =
        ReaderSelectionFeedback(
            activity.lifecycleScope,
            activity.lifecycle,
            { currentSelection(full = false) },
            { activity.window.decorView.performDeftHaptic(DeftHaptic.CHOICE) },
            callbacks.onSelection,
        )
    private val publicationResources =
        ContinuousReaderResources(session.opened.publication, activity.assets) {
            activity.runOnUiThread { if (!destroyed) callbacks.onError() }
        }
    val view: WebView =
        object : WebView(activity) {
            override fun startActionMode(
                callback: ActionMode.Callback,
                type: Int,
            ): ActionMode? = super.startActionMode(selectionCallback(callback), type)
        }.apply {
            settings.javaScriptEnabled = true
            settings.blockNetworkLoads = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.useWideViewPort = true
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor(theme.background))
            addJavascriptInterface(Bridge(), "DeftContinuous")
            webViewClient =
                object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse = publicationResources.response(request.url.toString())

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean = request.isForMainFrame || localPublicationUrl(request.url.toString()) == null

                    override fun onPageFinished(
                        view: WebView,
                        url: String,
                    ) {
                        if (url != ContinuousReaderResources.HOST_URL || destroyed) return
                        ready = true
                        script("deftContinuous.configure(${JSONObject.quote(css)});")
                        script("deftContinuous.annotations(${continuousAnnotations(annotations)});")
                        target?.let { go(it, targetSearch) }
                    }
                }
            loadUrl(ContinuousReaderResources.HOST_URL)
        }

    fun apply(
        preferences: ReaderPreferences,
        theme: ReaderTheme,
    ) {
        css = continuousReaderStyles(preferences, theme, session.fonts)
        animate = preferences.pageAnimation == PageAnimation.SLIDE
        view.setBackgroundColor(Color.parseColor(theme.background))
        if (ready) script("deftContinuous.configure(${JSONObject.quote(css)});")
    }

    fun go(
        locator: Locator,
        search: Boolean = false,
    ) {
        target = locator
        targetSearch = search
        awaitingRestore = locator
        if (!ready) return
        val href = JSONObject.quote(locator.href.toString().substringBefore('#'))
        val fragment = locator.locations.fragments.firstOrNull() ?: locator.href.toString().substringAfter('#', "")
        script(
            "deftContinuous.go($href,${locator.locations.progression ?: 0.0}," +
                "${JSONObject.quote(fragment)},${JSONObject.quote(locator.text.highlight.orEmpty())}," +
                "${JSONObject.quote(
                    locator.text.before.orEmpty(),
                )},${JSONObject.quote(locator.text.after.orEmpty())}," +
                "${locator.toJSON().optJSONObject("locations")?.optJSONObject("domRange") ?: "null"},$search);",
        )
    }

    fun autoScroll(
        pace: AutoScrollPace?,
        token: Int,
    ) {
        if (pace == null) {
            script("deftContinuous.pauseAutoScroll();")
        } else if (ready && !destroyed) {
            val positions = if (pace.measured) positionCounts.toString() else "null"
            script("deftContinuous.startAutoScroll(${pace.seconds},$token,$positions);")
        } else {
            callbacks.onAutoStopped(token)
        }
    }

    fun annotations(values: List<HighlightEntity>) {
        annotations = values
        if (ready) script("deftContinuous.annotations(${continuousAnnotations(values)});")
    }

    fun selectionTouch(down: Boolean) = selectionFeedback.touchChanged(down)

    fun turn(forward: Boolean) {
        val behavior = if (animate && ValueAnimator.areAnimatorsEnabled()) "smooth" else "instant"
        script("window.scrollBy({top:innerHeight*${if (forward) "0.85" else "-0.85"},behavior:'$behavior'});")
    }

    fun destroy() {
        selectionFeedback.close()
        destroyed = true
        ready = false
        view.stopLoading()
        view.removeJavascriptInterface("DeftContinuous")
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        view.destroy()
    }

    private fun script(value: String) {
        if (!destroyed) view.evaluateJavascript(value, null)
    }

    private fun selectionCallback(delegate: ActionMode.Callback) =
        readerSelectionCallback(
            activity,
            selectionFeedback,
            ReaderSelectionOwner(
                { currentSelection() },
                { script("deftContinuous.clearSelection();") },
                callbacks.onSelectionAction,
            ),
            delegate,
            notice = callbacks.onNotice,
        )

    private suspend fun currentSelection(full: Boolean = true): Locator? =
        suspendCancellableCoroutine { continuation ->
            view.evaluateJavascript("JSON.stringify(deftContinuous.selection(${!full}))") { value ->
                if (!continuation.isActive) return@evaluateJavascript
                val data = runCatching { JSONObject(JSONTokener(value).nextValue().toString()) }.getOrNull()
                val selected =
                    data?.let {
                        locator(it.optString("href"), it.optDouble("progression", 0.0))
                            ?.let { base -> selectionLocator(base, it) }
                    }
                continuation.resume(selected)
            }
        }

    // Reject malformed bridge input before reading publication metadata.
    @Suppress("ReturnCount")
    private fun locator(
        href: String,
        progression: Double,
    ): Locator? {
        if (!progression.isFinite()) return null
        val url = localPublicationUrl(href) ?: return null
        val publication = session.opened.publication
        val index = publication.readingOrder.indexOfFirst { it.href.toString().substringBefore('#') == url.toString() }
        if (index < 0) return null
        val positions = session.positions.filter { it.href == url }
        val progress = progression.coerceIn(0.0, 1.0)
        val position = positions.getOrNull((progress * positions.size).toInt().coerceAtMost(positions.lastIndex))
        val start =
            positions.firstOrNull()?.locations?.totalProgression ?: index.toDouble() / publication.readingOrder.size
        val next = session.positions.firstOrNull { (it.locations.totalProgression ?: 0.0) > start && it.href != url }
        val end = next?.locations?.totalProgression ?: 1.0
        return publication.locatorFromLink(publication.readingOrder[index])?.copy(
            locations =
                Locator.Locations(
                    progression = progress,
                    totalProgression = start + (end - start) * progress,
                    position = position?.locations?.position,
                ),
        )
    }

    private inner class Bridge {
        @JavascriptInterface fun location(
            href: String,
            progression: Double,
        ) = reportLocation(href, progression, automatic = false)

        @JavascriptInterface fun autoLocation(
            href: String,
            progression: Double,
        ) = reportLocation(href, progression, automatic = true)

        @JavascriptInterface fun autoStopped(token: Int) =
            activity.runOnUiThread {
                if (!destroyed) {
                    callbacks
                        .onAutoStopped(
                            token,
                        )
                }
            }

        private fun reportLocation(
            href: String,
            progression: Double,
            automatic: Boolean,
        ) {
            activity.runOnUiThread {
                if (!ready || destroyed) return@runOnUiThread
                val point = locator(href, progression) ?: return@runOnUiThread
                awaitingRestore?.let { expected ->
                    if (point.href.toString() != expected.href.toString().substringBefore('#')) return@runOnUiThread
                    awaitingRestore = null
                }
                if (automatic) callbacks.onAutoLocation(point) else callbacks.onLocation(point)
            }
        }

        @JavascriptInterface fun annotation(id: String) =
            activity.runOnUiThread {
                if (!destroyed) {
                    id
                        .toLongOrNull()
                        ?.takeIf { selected -> annotations.any { it.id == selected } }
                        ?.let(callbacks.onAnnotation)
                }
            }

        @JavascriptInterface fun tap() = activity.runOnUiThread { if (!destroyed) callbacks.onTap() }

        @JavascriptInterface fun image(href: String) =
            activity.runOnUiThread {
                if (destroyed) return@runOnUiThread
                localPublicationUrl(
                    href,
                )?.takeIf { session.opened.publication.linkWithHref(it) != null }?.let(callbacks.onImage)
            }

        @JavascriptInterface fun link(href: String) = activity.runOnUiThread { if (!destroyed) callbacks.onLink(href) }

        @JavascriptInterface fun error(href: String) =
            activity.runOnUiThread {
                if (!destroyed && localPublicationUrl(href) != null) {
                    awaitingRestore = null
                    callbacks.onError()
                }
            }
    }
}

internal data class ContinuousReaderCallbacks(
    val onLocation: (Locator) -> Unit,
    val onAutoLocation: (Locator) -> Unit,
    val onAutoStopped: (Int) -> Unit,
    val onTap: () -> Unit,
    val onImage: (Url) -> Unit,
    val onLink: (String) -> Unit,
    val onSelection: (Locator) -> Unit,
    val onSelectionAction: (ReaderSelectionAction, Locator) -> Unit,
    val onAnnotation: (Long) -> Unit,
    val onNotice: (String) -> Unit = {},
    val onError: () -> Unit,
)
