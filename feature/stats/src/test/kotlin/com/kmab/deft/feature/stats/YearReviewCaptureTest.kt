package com.kmab.deft.feature.stats

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class YearReviewCaptureTest {
    @get:Rule val compose = createComposeRule()

    @get:Rule val temp = TemporaryFolder()

    @Test fun exportIncludesContentBelowTheVisibleViewport() {
        var image: File? = null
        lateinit var capture: () -> Unit
        compose.setContent {
            val layer = rememberGraphicsLayer()
            val scope = rememberCoroutineScope()
            SideEffect {
                capture = {
                    scope.launch {
                        image = exportYearReviewImage(temp.root, layer, 2026)
                    }
                }
            }
            Column(Modifier.height(40.dp).verticalScroll(rememberScrollState())) {
                Column(Modifier.captureYearReview(layer)) {
                    Box(Modifier.size(80.dp).background(Color.Red))
                    Box(Modifier.size(80.dp).background(Color.Blue))
                }
            }
        }
        compose.onRoot().captureRoboImage(
            "build/reports/screenshots/year-share-viewport.png",
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
        compose.runOnIdle { capture() }
        compose.waitUntil(10_000) { image != null }
        val output = BitmapFactory.decodeFile(requireNotNull(image).path)
        assertEquals(80, output.width)
        assertEquals(160, output.height)
        assertEquals(Color.Red.toArgb(), output.getPixel(1, 1))
        assertEquals(Color.Blue.toArgb(), output.getPixel(1, output.height - 1))
    }
}
