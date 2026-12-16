package com.kmab.deft.library.organization

import com.kmab.deft.core.database.dao.OrganizationDao
import com.kmab.deft.core.database.entity.AuthorAliasEntity
import com.kmab.deft.core.model.AuthorNames

internal class AuthorOperations(
    private val dao: OrganizationDao,
) {
    suspend fun rename(
        id: Long,
        name: String,
    ) {
        val clean = OrganizationNames.name(AuthorNames.display(name))
        val key = AuthorNames.normalizedKey(clean)
        require(key.isNotBlank()) { "Enter an author name containing letters or numbers." }
        val authors = dao.authors()
        val old = requireNotNull(authors.find { it.id == id }) { "This author no longer exists." }
        val aliases = dao.authorAliases()
        require(
            authors.none { it.id != id && it.normalizedName == key } &&
                aliases.none { it.authorId != id && it.aliasNormalizedName == key },
        ) {
            "This name belongs to another author. Link the author names instead."
        }
        dao.updateAuthor(old.copy(name = clean, normalizedName = key, sortName = AuthorNames.sortName(clean)))
        dao.putAuthorAliases(listOf(AuthorAliasEntity(old.normalizedName, id)))
    }

    suspend fun merge(
        sourceId: Long,
        targetId: Long,
    ) {
        require(sourceId != targetId) { "Choose a different author to merge into." }
        val authors = dao.authors().associateBy { it.id }
        val source = requireNotNull(authors[sourceId]) { "The source author no longer exists." }
        val target = requireNotNull(authors[targetId]) { "The destination author no longer exists." }
        require(source.identityId == null && target.identityId == null) { "Choose two separate identities." }
        for (member in authors.values.filter { it.id == source.id || it.identityId == source.id }) {
            dao.updateAuthor(member.copy(identityId = target.id))
        }
    }

    suspend fun unlink(id: Long) {
        val author = requireNotNull(dao.authors().find { it.id == id })
        require(author.identityId != null) { "This name is already separate." }
        dao.updateAuthor(author.copy(identityId = null))
    }
}
