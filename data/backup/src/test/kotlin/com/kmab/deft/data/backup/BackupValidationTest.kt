package com.kmab.deft.data.backup

import android.content.Context
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.DatabaseModule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupValidationTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun startupCleansRetiredGenerationAndUnconfirmedPreview() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val abandoned =
            listOf("finished-restore", "restore-preview-unused").map {
                File(context.noBackupFilesDir, it).apply {
                    mkdirs()
                    File(this, "private").writeText("old data")
                }
            }
        BackupRecovery.applyPending(context)
        assertFalse(abandoned.any { it.exists() })
    }

    @Test
    fun rejectsWrongTypedKnownPreferenceBeforeInstallation() {
        val target = File(temp.root, "settings.pb")
        val bad = preferencesOf(stringPreferencesKey("grid_view") to "true")
        assertThrows(IllegalArgumentException::class.java) { runBlocking { portablePreferences(target, bad) } }
        assertFalse(target.exists())
    }

    @Test
    fun rejectsOversizedFontLabelBeforeWritingIt() {
        val archive = temp.newFile("invalid.zip")
        ZipOutputStream(archive.outputStream()).use {
            it.putNextEntry(ZipEntry("reader-fonts/import.label"))
            it.write(ByteArray(513))
            it.closeEntry()
        }
        val stage = temp.newFolder("stage")
        assertThrows(IllegalArgumentException::class.java) { BackupArchive.unpack(archive, stage) }
        assertFalse(File(stage, "reader-fonts/import.label").exists())
    }

    @Test
    fun rejectsUnknownFormatAndInvalidRecordedZoneOffset() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fixture = temp.newFile("fixture.zip")
        requireNotNull(javaClass.getResourceAsStream("/deft-backup-m7.zip")).use { input ->
            fixture.outputStream().use(input::copyTo)
        }
        val staged = temp.newFolder("new")
        BackupArchive.unpack(fixture, staged)
        val db = DatabaseModule.open(context, File(staged, "deft.db").path)
        try {
            val sql = db.openHelper.writableDatabase
            sql.execSQL("UPDATE books SET ratingOverride=2.7")
            assertThrows(IllegalArgumentException::class.java) { validateRestoredValues(sql) }
            sql.execSQL("UPDATE books SET ratingOverride=NULL")
            sql.execSQL("UPDATE books SET format='invalid'")
            assertThrows(IllegalArgumentException::class.java) { validateRestoredValues(sql) }
            sql.execSQL("UPDATE books SET format='EPUB'")
            sql.execSQL("UPDATE reading_sessions SET zoneOffsetSeconds=99999")
            assertThrows(IllegalArgumentException::class.java) { validateRestoredValues(sql) }
        } finally {
            db.close()
        }
    }

    @Test
    fun restoredRetentionSuppliesFreshDefaultAndPreservesActiveSchedule() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        File(context.filesDir, WEEKLY_RETENTION).writeText("9")
        assertEquals(9, retention(context))
        context
            .getSharedPreferences("weekly-backup", Context.MODE_PRIVATE)
            .edit()
            .putString("folder", "content://selected")
            .putInt("keep", 2)
            .commit()
        assertEquals(2, retention(context))
    }
}
