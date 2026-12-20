package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.IMAGE_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.application.port.StorageUsageReader
import org.jooq.DSLContext
import org.jooq.impl.DSL.sum
import org.springframework.stereotype.Repository
import java.util.UUID

/** Sums the distinct stored files per owner: one row per (owner, file), then their sizes. */
@Repository
class JooqStorageUsageReader(
    private val dsl: DSLContext,
) : StorageUsageReader {
    override fun storageBytes(owners: Set<UUID>): Map<UUID, Long> {
        if (owners.isEmpty()) return emptyMap()
        val files =
            dsl
                .selectDistinct(ITEM.OWNER_ID, IMAGE_ITEM.FILE_ID, IMAGE_ITEM.SIZE)
                .from(ITEM)
                .join(IMAGE_ITEM)
                .on(IMAGE_ITEM.ITEM_ID.eq(ITEM.ID))
                .where(ITEM.OWNER_ID.`in`(owners))
                .asTable("files")
        val owner = files.field(ITEM.OWNER_ID)!!
        val size = files.field(IMAGE_ITEM.SIZE)!!
        return dsl
            .select(owner, sum(size))
            .from(files)
            .groupBy(owner)
            .fetchMap({ it.value1()!! }, { it.value2()!!.toLong() })
    }
}
