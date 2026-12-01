package com.kmab.deft.feature.book

import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.feature.celebrate.FinishCover
import com.kmab.deft.feature.celebrate.FinishMoment
import com.kmab.deft.library.organization.OrganizationRepository
import com.kmab.deft.tracking.StatsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject

class FinishMoments
    @Inject
    constructor(
        private val stats: StatsRepository,
        private val settings: TrackingSettingsRepository,
        private val organization: OrganizationRepository,
    ) {
        internal fun bookStatistics(id: Long) = stats.observe().map { it.book(id) }.flowOn(Dispatchers.Default)

        suspend fun forFinish(
            bookId: Long,
            attempt: ReadThrough,
            visitStart: Instant?,
        ): FinishMoment =
            withContext(Dispatchers.Default) {
                val history = stats.observe().first()
                val prefs = settings.preferences.first()
                val end = attempt.endedAt ?: Instant.now()
                val today = end.atZone(attempt.endZoneOffsetSeconds.recordedZone()).toLocalDate()
                val before = history.beforeVisit(bookId, visitStart ?: Instant.MAX, attempt.id)
                val moment =
                    newMilestones(
                        before.summary(null, today, prefs.streakMinutes),
                        history.summary(null, today, prefs.streakMinutes),
                    )
                val series =
                    organization.get().categories.filter { category ->
                        category.isSeries && category.stats.finished == category.stats.total &&
                            category.books.any { it.book.book.id == bookId }
                    }
                val target = prefs.annualBookGoal
                val goal =
                    target != null && history.goals(today, target, null).yearFinished >= target &&
                        before.goals(today, target, null).yearFinished < target &&
                        settings.claimAnnualGoal(today.year, attempt.id)
                FinishMoment(
                    series = series.map { it.category.name },
                    covers =
                        series.firstOrNull()?.books.orEmpty().takeLast(FAN_COVER_COUNT).map {
                            val book = it.book.book
                            FinishCover(book.title, book.authorsDisplay, book.coverPath)
                        },
                    goal = target.takeIf { goal },
                    streak = moment.streak,
                    records = moment.records,
                )
            }
    }

private const val FAN_COVER_COUNT = 3
