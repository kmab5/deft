package com.kmab.deft.feature.reader

import android.util.AttributeSet
import android.view.LayoutInflater
import android.webkit.WebView

/** Set the network policy during XML inflation, before Readium can start its first or preloaded page. */
internal fun inflateOfflinePage(
    inflater: LayoutInflater,
    name: String,
    attrs: AttributeSet,
): WebView? {
    if (name != "org.readium.r2.navigator.R2WebView" && name != "org.readium.r2.navigator.R2BasicWebView") return null
    val page = inflater.createView(name, null, attrs) as WebView
    page.settings.blockNetworkLoads = true
    page.settings.allowContentAccess = false
    page.settings.allowFileAccess = false
    return page
}
