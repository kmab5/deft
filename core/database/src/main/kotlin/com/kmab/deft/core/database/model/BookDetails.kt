package com.kmab.deft.core.database.model

import com.kmab.deft.core.database.entity.BookContributorEntity
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.BookFileEntity
import com.kmab.deft.core.database.entity.BookIdentifierEntity
import com.kmab.deft.core.database.entity.EditionMatchEntity

data class BookDetails(
    val book: BookEntity,
    val authorsDisplay: String,
    val files: List<BookFileEntity>,
    val matchedEdition: EditionMatchEntity? = null,
    val identifiers: List<BookIdentifierEntity> = emptyList(),
    val contributors: List<BookContributorEntity> = emptyList(),
    val authorCredits: List<String> = emptyList(),
)
