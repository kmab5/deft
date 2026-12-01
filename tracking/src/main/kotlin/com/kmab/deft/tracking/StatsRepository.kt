package com.kmab.deft.tracking

import androidx.room.withTransaction
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.model.StatGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StatsRepository internal constructor(
    private val database: AppDatabase,
    private val cutoffs: Flow<Map<StatGroup, Long>> = flowOf(emptyMap()),
) {
    @Inject
    constructor(database: AppDatabase, settings: TrackingSettingsRepository) :
        this(database, settings.preferences.map { it.statsResetAt }.distinctUntilChanged())

    fun observeStreak(
        dates: Flow<LocalDate>,
        thresholds: Flow<Int>,
    ): Flow<ReadingStreak> {
        val sessions =
            database.invalidationTracker.createFlow("books", "reading_sessions").map {
                database.trackingDao().statsSessions().map { it.model() }
            }
        val days =
            combine(sessions, cutoffs) { rows, resets ->
                val start = resets[StatGroup.STREAKS]
                rows
                    .filter { start == null || it.startedAt.toEpochMilli() >= start }
                    .flatMap { it.hourSlices() }
                    .sumByKey({ it.date }, { it.seconds })
            }
        return combine(days, dates, thresholds) { activity, day, minutes -> activity.streakAt(day, minutes) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
    }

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
            }.combine(cutoffs) { history, resets -> history.withResets(resets) }
            .flowOn(Dispatchers.Default)
}
