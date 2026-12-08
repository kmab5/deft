package com.kmab.deft

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenWithLaunchTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val started = mutableListOf<Intent>()

    /**
     * Reader launches recorded so far; Deft's own activity launches are skipped. Runs the main looper first, since
     * the import's result reaches the screen and the reader launcher there.
     */
    private fun readers(): List<Intent> {
        shadowOf(Looper.getMainLooper()).idle()
        generateSequence { shadowOf(application).nextStartedActivity }.forEach { started += it }
        return started.filter { it.component?.className?.startsWith(READER_PACKAGE) == true }
    }

    private fun awaitLibrary() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("books_screen").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("books_screen").assertIsDisplayed()
    }

    private fun launch(uri: Uri): ActivityScenario<MainActivity> =
        ActivityScenario.launch(
            Intent(application, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri),
        )

    @Test fun httpsLinkStartsTheLibraryWithoutOpeningAFile() {
        launch(Uri.parse("https://kmab5.github.io/deft/")).use {
            awaitLibrary()
            compose.waitForIdle()
            assertTrue(compose.onAllNodesWithText("Opening", substring = true).fetchSemanticsNodes().isEmpty())
            assertTrue(compose.onAllNodesWithText(UNSUPPORTED_FILE).fetchSemanticsNodes().isEmpty())
            assertTrue(readers().isEmpty())
        }
    }

    @Test fun deftLinkStartsTheLibraryWithoutOpeningAFile() {
        launch(Uri.parse("deft://open")).use {
            awaitLibrary()
            assertTrue(compose.onAllNodesWithText(UNSUPPORTED_FILE).fetchSemanticsNodes().isEmpty())
            assertTrue(readers().isEmpty())
        }
    }

    @Test fun fileThatIsNotABookIsDeclinedWithANotice() {
        Robolectric.setupContentProvider(SentFiles::class.java, AUTHORITY)
        SentFiles.name = "holiday.zip"
        SentFiles.type = "application/zip"
        launch(Uri.parse("content://$AUTHORITY/sent/1")).use {
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(UNSUPPORTED_FILE).fetchSemanticsNodes().isNotEmpty()
            }
            awaitLibrary()
            assertTrue(readers().isEmpty())
        }
    }

    @Test fun newTextFileIsAddedAndOpensInTheReader() {
        Robolectric.setupContentProvider(SentFiles::class.java, AUTHORITY)
        SentFiles.name = "A Short Story.txt"
        SentFiles.type = "text/plain"
        launch(Uri.parse("content://$AUTHORITY/sent/2")).use {
            compose.waitUntil(10_000) { readers().isNotEmpty() }
            val reader = readers().single()
            assertEquals("com.kmab.deft.feature.reader.ReaderActivity", reader.component?.className)
            assertTrue(reader.getLongExtra("bookId", -1) > 0)
            assertTrue(reader.getBooleanExtra("allowIgnored", false))
        }
    }

    /** Stands in for a file manager that hands Deft a document with a temporary read grant. */
    class SentFiles : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor =
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
                addRow(arrayOf<Any>(name, CONTENT.size.toLong()))
            }

        override fun getType(uri: Uri) = type

        override fun openFile(
            uri: Uri,
            mode: String,
        ): ParcelFileDescriptor {
            val file = File.createTempFile("sent", ".bin", requireNotNull(context).cacheDir)
            file.writeBytes(CONTENT)
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri? = null

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0

        companion object {
            var name = "Book.txt"
            var type: String? = "text/plain"
            val CONTENT = "Chapter one\n\nIt was a short story.\n".toByteArray()
        }
    }

    private companion object {
        const val AUTHORITY = "com.kmab.deft.test.sent"
        const val READER_PACKAGE = "com.kmab.deft.feature.reader."
    }
}
