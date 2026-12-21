package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.content.domain.CollectionRef
import java.util.UUID

/** Names of the collections of a user, for the extension's "Save to" list (EXT-IMG-2). */
fun interface CollectionNameList {
    /** Every collection of the owner outside the trash, in the order of the collections list (CORE-COL-1). */
    fun listNames(owner: UUID): List<CollectionRef>
}
