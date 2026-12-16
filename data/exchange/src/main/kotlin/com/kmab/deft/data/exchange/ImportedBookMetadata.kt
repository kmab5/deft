package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.AuthorCatalogNameEntity
import com.kmab.deft.core.database.entity.BookAuthorEntity
import com.kmab.deft.core.database.entity.BookContributorEntity
import com.kmab.deft.core.database.entity.BookIdentifierEntity

internal fun BookIdentifierEntity.portableIdentifier() = ProfileIdentifier(provider, kind, scope, value)

internal suspend fun AppDatabase.importBookMetadata(
    target: ImportTarget,
    source: ImportBook,
    decision: ImportDecision,
) {
    mergeIdentifiers(target, source.identifiers, decision.useIncoming)
    val emptyLocal = target.authors.isBlank() && !target.authorCreditsHidden
    val applyAuthors = decision.useIncoming || decision.id == null || emptyLocal
    if (applyAuthors && source.authorCreditsHidden) {
        matchingDao().clearAuthorOverrides(target.id)
        matchingDao().hideExtractedAuthors(target.id, true)
    }
    if (source.credits.isEmpty()) return
    val authors = source.credits.filter { it.role == "author" }
    if (authors.isNotEmpty() && applyAuthors && !source.authorCreditsHidden) {
        matchingDao().clearAuthorOverrides(target.id)
        val links =
            authors.mapIndexed { position, credit ->
                BookAuthorEntity(target.id, authorDao().getOrCreate(credit.name), position, true, credit.name)
            }
        organizationDao().putAuthorLinks(links.distinctBy { it.authorId })
    }
    mergeContributors(target.id, source.credits)
    authors.filter { it in decision.confirmedLinks || it.platformNames.isNotEmpty() }.forEach {
        importCreditNames(it, it in decision.confirmedLinks, decision.useIncoming)
    }
}

private suspend fun AppDatabase.mergeContributors(
    id: Long,
    credits: List<ProfileCredit>,
) {
    val metadata = metadataDao()
    val roles = metadata.contributors(id)
    var position = (roles.lastOrNull()?.position ?: -1) + 1
    credits.distinct().filter { it.role != "author" }.forEach { credit ->
        if (roles.none { it.role == credit.role && it.name == credit.name }) {
            metadata.insertContributor(BookContributorEntity(id, position++, credit.role, credit.name))
        }
    }
}

private suspend fun AppDatabase.importCreditNames(
    credit: ProfileCredit,
    link: Boolean,
    incoming: Boolean,
) {
    val dao = organizationDao()
    val creditId = authorDao().getOrCreate(credit.name)
    val destination = credit.identity?.takeIf { link }?.let { authorDao().getOrCreate(it) }
    val people = dao.authors().associateBy { it.id }
    val author = people.getValue(creditId)
    var root = author.identityId ?: author.id
    if (destination != null) {
        val canonical = people.getValue(destination)
        val requested = canonical.identityId ?: canonical.id
        if (root != requested) {
            require(root == author.id && people.values.none { it.identityId == author.id }) {
                "An existing author identity conflicts with this link. Review the authors in the library."
            }
            dao.updateAuthor(author.copy(identityId = requested))
            root = requested
        }
    }
    val existing =
        dao
            .catalogNames()
            .filter { it.authorId == root }
            .map { it.catalog }
            .toSet()
    credit.platformNames.forEach { (catalog, name) ->
        if (incoming || catalog !in existing) dao.putCatalogName(AuthorCatalogNameEntity(root, catalog, name))
    }
}

private suspend fun AppDatabase.mergeIdentifiers(
    target: ImportTarget,
    incoming: List<ProfileIdentifier>,
    replace: Boolean,
) {
    if (incoming.isEmpty()) return
    val dao = metadataDao()
    val local = identifierKeys(target.identifiers, target.edition, target.isbns)
    val incomingKeys = incoming.mapNotNull { it.matchKey() }
    if (replace) {
        for (row in dao.identifiers(target.id)) {
            val key = row.portableIdentifier().matchKey() ?: continue
            if (key.conflictsWith(incomingKeys)) {
                dao.removeIdentifier(row)
            }
        }
    }
    for (id in incoming) {
        val key = id.matchKey() ?: continue
        val conflict = key.conflictsWith(local)
        if (replace || !conflict) {
            dao.insertIdentifier(BookIdentifierEntity(target.id, id.provider, id.kind, id.scope, id.value))
        }
    }
}

private fun ProfileIdentifier.conflictsWith(keys: Collection<ProfileIdentifier>) =
    scope == "edition" && this !in keys && keys.any(::sameType)
