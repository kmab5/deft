package com.kmab.deft.feature.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.kmab.deft.core.designsystem.DeftTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h852dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalRoborazziApi::class)
class NoticeScreensTest {
    @get:Rule val compose = createComposeRule()

    private val entries =
        listOf(
            "assets/licenses/literata-OFL.txt",
            "assets/licenses/atkinsonhyperlegible-OFL.txt",
            "assets/licenses/SpaceGrotesk-OFL.txt",
            "assets/licenses/readium-BSD-3-Clause.txt",
            "assets/licenses/native-pages.txt",
            "assets/licenses/libmobi-LGPL-3.0.txt",
            "assets/licenses/AndroidSVG-Apache-2.0.txt",
            "META-INF/jsoup/LICENSE",
            "assets/licenses/Lucide-ISC.txt",
            "assets/licenses/something-new.txt",
        ).map { noticeEntry(it) }

    private val oflText =
        """
        Copyright 2017 The Literata Project Authors (https://github.com/googlefonts/literata)

        This Font Software is licensed under the SIL Open Font License, Version 1.1.

        PREAMBLE
        The goals of the Open Font License (OFL) are to stimulate worldwide
        development of collaborative font projects.

        1) Neither the Font Software nor any of its individual components,
        in Original or Modified Versions, may be sold by itself.
        """.trimIndent()

    @After fun resetScale() = RuntimeEnvironment.setFontScale(1f)

    @Test fun noticesAreGroupedTilesThatOpenTheirText() {
        var opened: NoticeEntry? = null
        compose.setContent {
            DeftTheme(darkTheme = false) { NoticeList(entries, rememberScrollState(), {}) { opened = it } }
        }
        capture("settings-notices-paper")
        NoticeGroup.entries.forEach { compose.onNodeWithText(it.heading).performScrollTo().assertExists() }
        compose
            .onNodeWithContentDescription("Literata, SIL Open Font License, open license text")
            .performScrollTo()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("assets/licenses/literata-OFL.txt", opened?.path)
        // A notice no rule recognises is still listed, without a license label.
        compose
            .onNodeWithContentDescription("something new, open license text")
            .performScrollTo()
            .performClick()
        assertEquals("assets/licenses/something-new.txt", opened?.path)
    }

    @Test fun tilesStayUsableInInkAtDoubleTextSize() {
        RuntimeEnvironment.setFontScale(2f)
        var opened: NoticeEntry? = null
        compose.setContent {
            DeftTheme(darkTheme = true) { NoticeList(entries, rememberScrollState(), {}) { opened = it } }
        }
        capture("settings-notices-ink-large")
        compose
            .onNodeWithContentDescription(
                "PDFium, DjVuLibre and supporting libraries, several licenses, open license text",
            ).performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("assets/licenses/native-pages.txt", opened?.path)
        compose
            .onNodeWithContentDescription("Lucide, ISC License, open license text")
            .performScrollTo()
            .performClick()
        assertEquals("assets/licenses/Lucide-ISC.txt", opened?.path)
    }

    @Test fun listShowsLoadingState() {
        compose.setContent { DeftTheme(darkTheme = false) { NoticeList(null, rememberScrollState(), {}, {}) } }
        compose.onNodeWithText("Loading licenses…").assertExists()
    }

    @Test fun listSaysWhenNoticesCannotBeRead() {
        compose.setContent { DeftTheme(darkTheme = false) { NoticeList(emptyList(), rememberScrollState(), {}, {}) } }
        compose.onNodeWithText("The packaged notices could not be read.").assertExists()
    }

    @Test fun detailShowsGroupLicenseKindAndFormattedText() {
        RuntimeEnvironment.setFontScale(1.5f)
        var back = 0
        compose.setContent {
            DeftTheme(darkTheme = true) { NoticeDetail(entries.first(), formatNotice(oflText)) { back++ } }
        }
        capture("settings-notice-detail-ink-large")
        compose.onNodeWithText("Literata").assertExists()
        compose.onNodeWithContentDescription("fonts").assertExists()
        compose.onNodeWithContentDescription("SIL Open Font License").assertExists()
        compose.onNodeWithTag("notice-text").assertExists()
        compose
            .onNodeWithText("Copyright 2017 The Literata Project Authors (https://github.com/googlefonts/literata)")
            .assertExists()
        compose.onNodeWithText("PREAMBLE").assertExists()
        compose.onNodeWithContentDescription("back").performClick()
        assertEquals(1, back)
    }

    @Test fun detailShowsLoadingState() {
        compose.setContent { DeftTheme(darkTheme = false) { NoticeDetail(entries.first(), null) {} } }
        compose.onNodeWithText("Loading licenses…").assertExists()
        capture("settings-notice-detail-paper-loading")
    }

    @Test fun detailSaysWhenTheNoticeCannotBeRead() {
        compose.setContent { DeftTheme(darkTheme = false) { NoticeDetail(entries.first(), emptyList()) {} } }
        compose.onNodeWithText("The packaged notices could not be read.").assertExists()
    }

    private fun capture(name: String) {
        val output = File("build/reports/screenshots/$name.png").also { it.parentFile?.mkdirs() }
        compose.onRoot().captureRoboImage(
            output.path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }
}
