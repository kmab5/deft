package com.kmab.deft.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class RestoreSwitchTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun restartAtEachJournalBoundaryInstallsOneCompleteGeneration() {
        for (boundary in 0..6) {
            val live = temp.newFolder("live-$boundary")
            val pending = temp.newFolder("pending-$boundary")
            val staged = File(pending, "new").apply { mkdir() }
            val previous = File(pending, "old").apply { mkdir() }
            val absent = File(pending, "absent").apply { mkdir() }
            File(live, "db").writeText("original")
            File(live, "stale-wal").writeText("obsolete")
            File(staged, "db").writeText("restored")
            File(staged, "font").writeText("restored font")
            val operations =
                listOf<() -> Unit>(
                    { File(live, "db").atomicMove(File(previous, "db")) },
                    { File(staged, "db").atomicMove(File(live, "db")) },
                    { File(absent, "font").createNewFile() },
                    { File(staged, "font").atomicMove(File(live, "font")) },
                    { File(live, "stale-wal").atomicMove(File(previous, "stale-wal")) },
                    { File(absent, "unused").createNewFile() },
                )
            operations.take(boundary).forEach { it() }
            val targets = listOf("db", "font", "stale-wal", "unused").associateWith { File(live, it) }
            restoreSwitch(pending, targets)
            assertEquals("restored", File(live, "db").readText())
            assertEquals("restored font", File(live, "font").readText())
            assertFalse(File(live, "stale-wal").exists())
            assertFalse(pending.exists())
        }
    }

    @Test
    fun failedInstallCanReinstateEntirePreviousGeneration() {
        val live = temp.newFolder("live")
        val pending = temp.newFolder("pending")
        val staged = File(pending, "new").apply { mkdir() }
        File(live, "db").writeText("previous database")
        File(staged, "db").writeText("replacement")
        File(staged, "font").writeText("new font")
        val blocker = File(live, "unavailable").apply { writeText("file") }
        val targets = mapOf("db" to File(live, "db"), "font" to File(blocker, "font"))
        assertThrows(IOException::class.java) { restoreSwitch(pending, targets) }
        val rollback = File(pending.parentFile, "abandoned")
        pending.atomicMove(rollback)
        restorePrevious(rollback, targets)
        assertEquals("previous database", File(live, "db").readText())
        assertFalse(File(blocker, "font").exists())
        assertFalse(rollback.exists())
    }
}
