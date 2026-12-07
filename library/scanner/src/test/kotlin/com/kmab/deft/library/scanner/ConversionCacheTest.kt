package com.kmab.deft.library.scanner

import com.kmab.deft.core.model.ContentHash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class ConversionCacheTest {
    @get:Rule val temp = TemporaryFolder()
    private val firstEdition = PreparedEdition(ContentHash("a".repeat(64)), 1)
    private val secondEdition = PreparedEdition(ContentHash("b".repeat(64)), 1)
    private val thirdEdition = PreparedEdition(ContentHash("c".repeat(64)), 1)

    @Test fun concurrentOpensPublishOnceAndClearWaitsForLastLease() =
        runBlocking {
            val cache = ConversionCache(temp.newFolder())
            val writes = AtomicInteger()
            val leases =
                (1..8)
                    .map {
                        async(Dispatchers.IO) {
                            cache.acquire(firstEdition, { 1000 }) { file ->
                                writes.incrementAndGet()
                                file.writeText("ebook")
                            }
                        }
                    }.awaitAll()
            assertEquals(1, writes.get())
            cache.clear()
            leases.drop(1).forEach { it.close() }
            assertEquals("ebook", leases.first().file.readText())
            leases.first().close()
            assertFalse(leases.first().file.exists())
        }

    @Test fun firstUseAfterProcessDeathFinishesClearingThePreviouslyOpenBook() =
        runBlocking {
            val directory = temp.newFolder()
            val oldProcess = ConversionCache(directory)
            val book = oldProcess.acquire(firstEdition, { 100 }) { it.writeText("open book") }
            oldProcess.clear()
            assertTrue(book.file.exists())
            val restarted = ConversionCache(directory)
            assertEquals(0L, restarted.reclaimableBytes())
            assertFalse(book.file.exists())
        }

    @Test fun cancellationDuringConversionCleansTheStageAndAllowsARetry() =
        runBlocking {
            val cache = ConversionCache(temp.newFolder())
            val writing = kotlinx.coroutines.CompletableDeferred<Unit>()
            val resume = java.util.concurrent.CountDownLatch(1)
            val job =
                async(Dispatchers.IO) {
                    cache.acquire(firstEdition, { 100 }) {
                        it.writeText("partial")
                        writing.complete(Unit)
                        check(resume.await(10, java.util.concurrent.TimeUnit.SECONDS))
                    }
                }
            writing.await()
            job.cancel()
            resume.countDown()
            job.join()
            assertEquals(0L, cache.sizeBytes())
            cache.acquire(firstEdition, { 100 }) { it.writeText("fresh") }.use {
                assertEquals("fresh", it.file.readText())
            }
        }

    @Test fun clearWhilePreparingRetainsTheResultOnlyUntilClosed() =
        runBlocking {
            val cache = ConversionCache(temp.newFolder())
            val writing = kotlinx.coroutines.CompletableDeferred<Unit>()
            val resume = java.util.concurrent.CountDownLatch(1)
            val job =
                async(Dispatchers.IO) {
                    cache.acquire(firstEdition, { 100 }) {
                        writing.complete(Unit)
                        check(resume.await(10, java.util.concurrent.TimeUnit.SECONDS))
                        it.writeText("prepared")
                    }
                }
            writing.await()
            cache.clear()
            resume.countDown()
            job.await().use { assertEquals("prepared", it.file.readText()) }
            assertEquals(0L, cache.sizeBytes())
        }

    @Test fun backgroundUsesOnlyUnusedSpaceAndDemandEvictsTheLeastRecentlyUsedClosedBook() =
        runBlocking {
            val cache = ConversionCache(temp.newFolder())
            val firstFile = cache.acquire(firstEdition, { 10 }) { it.writeText("first") }.use { it.file }
            val secondFile =
                cache.acquire(secondEdition, { 10 }, background = true) { it.writeText("next") }.use { it.file }
            firstFile.setLastModified(1)
            secondFile.setLastModified(2)
            assertThrows(PreparationSkipped::class.java) {
                runBlocking { cache.acquire(thirdEdition, { 10 }, background = true) { it.writeText("three") } }
            }
            assertTrue(firstFile.exists())
            assertEquals(9L, cache.reclaimableBytes())
            cache.acquire(thirdEdition, { 10 }) { it.writeText("three") }.use {
                assertFalse(firstFile.exists())
                assertTrue(secondFile.exists())
                assertEquals(4L, cache.reclaimableBytes())
            }
        }

    @Test fun foregroundJoinsMatchingBackgroundAndCanOpenAnotherBookImmediately() =
        runBlocking {
            val cache = ConversionCache(temp.newFolder())
            val started = kotlinx.coroutines.CompletableDeferred<Unit>()
            val finish = java.util.concurrent.CountDownLatch(1)
            val work =
                async(Dispatchers.IO) {
                    cache
                        .acquire(firstEdition, { 100 }, background = true) {
                            started.complete(Unit)
                            check(finish.await(10, java.util.concurrent.TimeUnit.SECONDS))
                            it.writeText("joined")
                        }.close()
                }
            started.await()
            assertEquals(setOf(firstEdition.hash.hex), cache.preparing.value)
            val same =
                async(Dispatchers.IO) { cache.acquire(firstEdition, { 100 }) { error("Duplicate preparation") } }
            try {
                cache.acquire(thirdEdition, { 100 }) { it.writeText("other") }.close()
            } finally {
                finish.countDown()
            }
            same.await().use { assertEquals("joined", it.file.readText()) }
            work.await()
            assertTrue(cache.preparing.value.isEmpty())
        }

    @Test fun failedWritesAreRemovedAndVersionsAndEvictionAreIndependent() =
        runBlocking {
            val directory = temp.newFolder()
            val cache = ConversionCache(directory)
            assertThrows(IOException::class.java) {
                runBlocking {
                    cache.acquire(firstEdition, { 100 }) { file ->
                        file.writeText("partial")
                        throw IOException("source revoked")
                    }
                }
            }
            assertTrue(directory.listFiles()!!.isEmpty())
            val first = cache.acquire(firstEdition, { 100 }) { it.writeText("one") }
            first.close()
            val second = cache.acquire(firstEdition.copy(converterVersion = 2), { 3 }) { it.writeText("two") }
            assertFalse(first.file.exists())
            assertEquals("two", second.file.readText())
            cache.trim(0)
            assertTrue(second.file.exists())
            second.close()
            assertEquals(0L, cache.sizeBytes())
        }
}
