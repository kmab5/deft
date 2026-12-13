package com.kmab.deft.data.exchange

internal enum class ImportField(
    val label: String,
) {
    HISTORY("reading history and status"),
    RATING("ratings"),
    FAVORITE("favorites"),
    REVIEW("reviews"),
    CATEGORIES("categories and order"),
    ANNOTATIONS("notes and highlights"),
}

internal fun ImportBook.selected(fields: Set<ImportField>): ImportBook =
    copy(
        state = state.takeIf { ImportField.HISTORY in fields },
        attempts =
            attempts.filter { ImportField.HISTORY in fields }.map {
                if (ImportField.RATING in fields) it else it.copy(rating = null)
            },
        explicitRating = explicitRating || ImportField.HISTORY !in fields,
        rating = rating.takeIf { ImportField.RATING in fields },
        favorite = favorite.takeIf { ImportField.FAVORITE in fields },
        review = review.takeIf { ImportField.REVIEW in fields },
        categories = categories.filterValues { ImportField.CATEGORIES in fields },
        annotations = annotations.filter { ImportField.ANNOTATIONS in fields },
    )
