package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.application.port.CollectionNameList
import io.projectmagnest.core.content.domain.CollectionRef
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.util.UUID

/** Collection names from `content.collection`, with the index of the collections list. */
@Repository
class JooqCollectionNameList(
    private val dsl: DSLContext,
) : CollectionNameList {
    override fun listNames(owner: UUID): List<CollectionRef> =
        dsl
            .select(COLLECTION.ID, COLLECTION.NAME, COLLECTION.HIDDEN_AT)
            .from(COLLECTION)
            .where(COLLECTION.OWNER_ID.eq(owner))
            .and(COLLECTION.DELETED_AT.isNull)
            .orderBy(COLLECTION.SORT_AT.desc(), COLLECTION.ID.desc())
            .fetch { CollectionRef(it.value1()!!, it.value2()!!, hidden = it.value3() != null) }
}
