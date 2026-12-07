package com.kmab.deft.library.scanner

import com.kmab.deft.core.model.ContentHash
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** Serialize background conversions, while a tap joins only work for that exact edition and options. */
internal class PreparationRequests {
    private class Request {
        val lock = Mutex()
        var users = 0
        var foreground = 0
    }

    private val requests = mutableMapOf<File, Request>()
    private val active = mutableMapOf<String, Int>()
    private val status = MutableStateFlow(emptySet<String>())
    val preparing = status.asStateFlow()
    private val backgroundLock = Mutex()

    suspend fun <T> run(
        file: File,
        background: Boolean,
        work: suspend () -> T,
    ): T {
        if (background) return backgroundLock.withLock { runForFile(file, true, work) }
        return runForFile(file, false, work)
    }

    @Synchronized fun hasForeground(file: File) = (requests[file]?.foreground ?: 0) > 0

    @Synchronized fun markPreparing(
        hash: ContentHash,
        starting: Boolean,
    ) {
        val count = (active[hash.hex] ?: 0) + if (starting) 1 else -1
        if (count == 0) active.remove(hash.hex) else active[hash.hex] = count
        status.value = active.keys.toSet()
    }

    private suspend fun <T> runForFile(
        file: File,
        background: Boolean,
        work: suspend () -> T,
    ): T {
        val request =
            synchronized(this) {
                requests.getOrPut(file, ::Request).also {
                    it.users++
                    if (!background) it.foreground++
                }
            }
        try {
            return request.lock.withLock { work() }
        } finally {
            synchronized(this) {
                request.users--
                if (!background) request.foreground--
                if (request.users == 0) requests.remove(file)
            }
        }
    }
}
