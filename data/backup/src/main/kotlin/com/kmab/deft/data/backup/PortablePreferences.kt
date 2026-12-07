package com.kmab.deft.data.backup

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import java.io.File

// Only explicitly portable Deft settings can enter an archive, including backups created by a worker.
private val settingTypes =
    buildMap<String, kotlin.reflect.KClass<*>> {
        listOf(
            "advanced_search",
            "conversion_background",
            "appearance_celebrations",
            "author_reverse",
            "book_favorites_only",
            "book_sort_reversed",
            "category_grid_view",
            "category_reverse",
            "compact_year_heatmap",
            "grid_view",
            "group_categories_by_type",
            "series_auto_fill",
            "show_missing",
            "tracking_indicator",
            "year_review_books",
            "year_review_rhythm",
        ).forEach { put(it, Boolean::class) }
        put("book_minimum_rating", Double::class)
        listOf(
            "annual_book_goal",
            "conversion_limit_mib",
            "daily_reading_goal",
            "streak_minutes",
            "tracking_fixed_layout_idle_minutes",
            "tracking_minimum_session_seconds",
            "tracking_reflowable_idle_minutes",
        ).forEach { put(it, Int::class) }
        listOf(
            "book_category_filter",
            "category_type_filter",
            "last_scan_at",
        ).forEach { put(it, Long::class) }
        listOf(
            "appearance_app_theme",
            "author_rating",
            "author_sort",
            "author_state",
            "book_grid_size",
            "book_list_size",
            "book_sort",
            "category_review",
            "category_sort",
            "category_state",
            "reader_custom_themes",
            "reader_preferences",
            "year_review_featured_metric",
        ).forEach { put(it, String::class) }
        listOf(
            "book_format_filter",
            "book_state_filter",
            "enabled_formats",
            "year_review_hidden_details",
            "year_review_hidden_metrics",
        ).forEach { put(it, Set::class) }
    }

internal suspend fun portablePreferences(
    target: File,
    fresh: Preferences? = null,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val working = File(target.parentFile, "portable.preferences_pb")
    if (fresh == null) target.copyTo(working)
    try {
        val store = PreferenceDataStoreFactory.create(scope = scope) { working }
        val source = fresh ?: store.data.first()
        val filtered = source.toMutablePreferences()
        source.asMap().forEach { (key, value) ->
            val type = expectedType(key.name)
            if (type == null) {
                filtered.remove(key)
            } else {
                require(type.isInstance(value)) { "Invalid setting in backup: ${key.name}." }
            }
        }
        store.updateData { filtered }
    } finally {
        scope.coroutineContext[Job]?.cancelAndJoin()
    }
    if (!working.exists()) check(working.createNewFile())
    working.atomicMove(target)
}

private val resetKeys =
    com.kmab.deft.core.model.StatGroup.entries
        .map { "stats_reset_${it.name}" }
        .toSet()

private fun expectedType(name: String): kotlin.reflect.KClass<*>? {
    val goalYear = name.removePrefix("achieved_book_goal_")
    if (name in resetKeys || goalYear != name && goalYear.toIntOrNull() != null) return Long::class
    return settingTypes[name]
}
