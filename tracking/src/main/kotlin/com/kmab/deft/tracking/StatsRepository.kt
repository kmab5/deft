package com.kmab.deft.tracking

import androidx.room.withTransaction
import com.kmab.deft.core.database.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StatsRepository
    @Inject
    constructor(
        private val database: AppDatabase,
    ) {
        fun observe(): Flow<StatsHistory> =
            database.invalidationTracker
                .createFlow("books", "authors", "book_authors", "read_throughs", "reading_sessions")
                .map {
                    database.withTransaction {
                        val dao = database.trackingDao()
                        val authors = dao.statsAuthors().groupBy({ it.bookId }, { it.name })
                        val books =
                            dao.statsBooks().map {
                                StatsBook(
                                    it.id,
                                    it.title,
                                    authors[it.id].orEmpty(),
                                    it.format,
                                    it.pageCount,
                                    it.totalProgression,
                                    it.rating,
                                    it.coverPath,
                                )
                            }
                        StatsHistory(
                            books,
                            dao.statsReadThroughs().map { it.model() },
                            dao.statsSessions().map { it.model() },
                        )
                    }
                }.flowOn(Dispatchers.Default)
    }
