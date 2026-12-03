package com.kmab.deft.feature.reader

import android.content.Context
import android.view.LayoutInflater
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflinePageInflaterTest {
    @Test fun everyPagedWebViewBlocksNetworkAtConstruction() {
        val inflater = LayoutInflater.from(ApplicationProvider.getApplicationContext<Context>())
        val attrs = Robolectric.buildAttributeSet().build()
        for (type in listOf("R2WebView", "R2BasicWebView")) {
            val view = requireNotNull(inflateOfflinePage(inflater, "org.readium.r2.navigator.$type", attrs))
            assertTrue(view.settings.blockNetworkLoads)
            assertFalse(view.settings.allowFileAccess)
            assertFalse(view.settings.allowContentAccess)
            view.destroy()
        }
    }
}
