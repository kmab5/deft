package com.kmab.deft

import android.app.Activity
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExportFormatFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private data class Example(
        val label: String,
        val prefix: String,
        val extension: String,
        val header: String,
    ) {
        val mime get() = if (extension == "json") "application/json" else "text/csv"
    }

    private val formats =
        listOf(
            Example("Goodreads CSV", "deft-books-", "csv", "Book Id,Title,Author,"),
            Example("Hardcover CSV", "deft-hardcover-", "csv", "Title,Author,Status,"),
            Example("StoryGraph CSV", "deft-storygraph-", "csv", "Title,Authors,Contributors,ISBN/UID,"),
            Example("Reading Profile", "deft-profile-", "json", "{"),
        )

    @Test fun createDocumentUsesTheVisibleFormatAfterEverySelection() {
        openExportWithOneMatch()
        val activity = compose.activity
        val shadow = shadowOf(activity)
        formats.forEach { example ->
            selectAndTap(example, "save file")
            compose.waitUntil(10_000) { shadow.peekNextStartedActivityForResult() != null }
            val request = shadow.nextStartedActivityForResult
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.intent.action)
            assertEquals(example.mime, request.intent.type)
            val filename = requireNotNull(request.intent.getStringExtra(Intent.EXTRA_TITLE))
            checkFilename(filename, example)
            val output = File(activity.cacheDir, "exchange").walk().single { it.name == filename }
            assertTrue(output.readText().startsWith(example.header))
            compose.runOnUiThread {
                activity.activityResultRegistry.dispatchResult(request.requestCode, Activity.RESULT_CANCELED, Intent())
            }
            compose.waitUntil(10_000) { !output.exists() }
        }
    }

    @Test fun sharedStreamMatchesTheSelectedFormatAfterEverySelection() {
        // AndroidX FileProvider's URI mapping expects Android's '/' canonical paths.
        assumeTrue(File.separatorChar == '/')
        openExportWithOneMatch()
        val activity = compose.activity
        val shadow = shadowOf(activity)
        formats.forEach { example ->
            selectAndTap(example, "share")
            compose.waitUntil(10_000) { shadow.peekNextStartedActivity() != null }
            val chooser = shadow.nextStartedActivity
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)
            val send = requireNotNull(chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals(example.mime, send.type)
            val stream = requireNotNull(send.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
            checkFilename(requireNotNull(stream.lastPathSegment), example)
            val content =
                requireNotNull(activity.contentResolver.openInputStream(stream)).bufferedReader().use { it.readText() }
            assertTrue(content.startsWith(example.header))
        }
    }

    @Test fun editingAGroupChangesTheRepresentativeInTheSavedProfile() {
        openExportWithOneMatch(anotherEdition = true)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("group similar editions").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("group similar editions").performScrollTo().performClick()
        compose.onNodeWithText("edit").performClick()
        compose.onNodeWithText("use as representative").performClick()
        compose.onNodeWithText("save group").performClick()
        compose.onNodeWithContentDescription("close").performClick()
        compose.onNodeWithText("1 book to export").assertIsDisplayed()
        compose.onNodeWithText("save file").performClick()
        val shadow = shadowOf(compose.activity)
        compose.waitUntil(10_000) { shadow.peekNextStartedActivityForResult() != null }
        val request = shadow.nextStartedActivityForResult
        val filename = requireNotNull(request.intent.getStringExtra(Intent.EXTRA_TITLE))
        val file = File(compose.activity.cacheDir, "exchange").walk().single { it.name == filename }
        val books = JSONObject(file.readText()).getJSONArray("books")
        assertEquals(1, books.length())
        assertEquals("b".repeat(64), books.getJSONObject(0).getString("contentHash"))
        compose.runOnUiThread {
            compose.activity.activityResultRegistry.dispatchResult(
                request.requestCode,
                Activity.RESULT_CANCELED,
                Intent(),
            )
        }
    }

    private fun checkFilename(
        filename: String,
        example: Example,
    ) {
        assertTrue(filename, filename.startsWith(example.prefix))
        assertTrue(filename, filename.endsWith(".${example.extension}"))
    }

    private fun selectAndTap(
        example: Example,
        action: String,
    ) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(example.label).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(example.label).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText(example.label).assertIsSelected()
        compose.onNodeWithText(action).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun openExportWithOneMatch(anotherEdition: Boolean = false) {
        compose.onNodeWithContentDescription("more options").performClick()
        compose.onNodeWithText("settings").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("backup & export").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        val db = compose.activity.getDatabasePath("deft.db")
        SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL(
                """INSERT INTO books (id, contentHash, format, title, sortTitle, drmProtected, ignored, addedAt)
                   VALUES (873, ?, 'EPUB', 'Fixture title', 'fixture title', 0, 0, 0)""",
                arrayOf("a".repeat(64)),
            )
            it.execSQL(
                """INSERT INTO edition_matches (bookId, editionId, workId, canonicalTitle, canonicalAuthors)
                   VALUES (873, 'OL1M', 'OL1W', 'Fixture title', '["Fixture author"]')""",
            )
            if (anotherEdition) {
                it.execSQL(
                    """INSERT INTO books (id, contentHash, format, title, sortTitle, drmProtected, ignored, addedAt)
                       VALUES (874, ?, 'PDF', 'Printed edition', 'printed edition', 0, 0, 0)""",
                    arrayOf("b".repeat(64)),
                )
                it.execSQL(
                    """INSERT INTO edition_matches (bookId, editionId, workId, canonicalTitle, canonicalAuthors)
                       VALUES (874, 'OL2M', 'OL1W', 'Fixture title', '["Fixture author"]')""",
                )
            }
        }
        val label = "export CSV or Reading Profile"
        compose.waitUntil(10_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(label).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    }
}
