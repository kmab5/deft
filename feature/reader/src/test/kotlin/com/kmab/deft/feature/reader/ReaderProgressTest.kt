package com.kmab.deft.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderProgressTest {
    private val positions =
        (0..4).map { index ->
            Locator(
                href = requireNotNull(Url("chapter-$index.xhtml")),
                mediaType = MediaType.XHTML,
                title = "Chapter $index",
                locations = Locator.Locations(position = index + 1, totalProgression = index * 0.2),
            )
        }

    @Test fun scrubPreviewsTargetChapterAndStableLocation() {
        assertEquals("Chapter 3", progressTarget(positions, 0.7f)?.title)
        assertEquals("page 4 / 5", progressLabel(0.7f, positions, true))
        assertEquals("70%", progressLabel(0.7f, positions, false))
        assertEquals("page 5 / 5", progressLabel(1f, positions, true))
        assertEquals("0%", progressLabel(0f, emptyList(), true))
    }

    @Test fun remainingTimeUsesLiveProgressAndOmitsUnavailableEstimates() {
        assertEquals("2h 30m left", remainingTimeLabel(0.5f, 100, 20.0))
        assertEquals("30m left", remainingTimeLabel(0.5f, 10, 10.0))
        assertEquals("<1m left", remainingTimeLabel(0.999f, 10, 10.0))
        assertEquals("0m left", remainingTimeLabel(1f, 10, 10.0))
        assertEquals(null, remainingTimeLabel(0.5f, 100, null))
        assertEquals(null, remainingTimeLabel(0.5f, 0, 20.0))
    }

    @Test fun unnamedLocationsUseTheChapterNameInsteadOfSpineSectionNumbers() {
        val point = positions[2].copy(title = null)
        val chapter = Link(point.href, title = "The old house")
        assertEquals("The old house", ChapterLabels(listOf(chapter), listOf(chapter)).title(point))
        assertEquals("Chapter 2", ChapterLabels(listOf(chapter), listOf(chapter)).title(positions[2]))
        assertEquals("chapter 1", ChapterLabels(emptyList(), listOf(chapter.copy(title = null))).title(point))
    }

    @Test fun continuationSpineResourceKeepsItsLogicalChapterName() {
        val chapter = Link(positions[0].href, title = "The harbor")
        val nextPage = Link(positions[1].href)
        val point = positions[1].copy(title = null)
        assertEquals("The harbor", ChapterLabels(listOf(chapter), listOf(chapter, nextPage)).title(point))
    }

    @Test fun fragmentChapterUsesItsOwnTitleBeforeTheParentResourceTitle() {
        val child = Link(requireNotNull(Url("chapter-2.xhtml#arrival")), title = "Arrival")
        val parent = Link(requireNotNull(Url("chapter-2.xhtml")), title = "Part two", children = listOf(child))
        val point = positions[2].copy(href = child.url(), title = null)
        assertEquals("Arrival", ChapterLabels(listOf(parent), listOf(parent)).title(point))
    }
}
