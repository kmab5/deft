package com.kmab.deft.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class BackupRetentionTest {
    @Test
    fun removesOnlyOldOwnedUnchangedDocuments() {
        val files = mutableMapOf("a" to "1", "b" to "replacement", "d" to "4", "manual" to "5")
        val ledger = listOf(OwnedBackup("a", "1"), OwnedBackup("b", "2"), OwnedBackup("c", "3"), OwnedBackup("d", "4"))
        assertEquals(listOf(ledger.last()), retainBackups(ledger, 1, files::get) { files.remove(it) })
        assertEquals(setOf("b", "d", "manual"), files.keys)
    }

    @Test
    fun deleteFailureLeavesRetriedLedgerUsable() {
        val entries = listOf(OwnedBackup("one", "1"), OwnedBackup("two", "2"))
        assertThrows(IOException::class.java) {
            retainBackups(entries, 1, { "1" }) { throw IOException("Permission lost") }
        }
        assertEquals(2, entries.size)
    }
}
