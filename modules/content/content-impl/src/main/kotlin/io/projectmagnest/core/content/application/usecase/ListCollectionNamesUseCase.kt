package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CollectionNameList
import io.projectmagnest.core.content.domain.CollectionRef
import java.util.UUID

/**
 * Ids and names of all the owner's collections outside the trash, for the extension's "Save to" list (EXT-IMG-2).
 * Not paged: people keep at most a few hundred collections, and the list must be complete to search in.
 */
class ListCollectionNamesUseCase(
    private val names: CollectionNameList,
) {
    fun execute(owner: UUID): List<CollectionRef> = names.listNames(owner)
}
