package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COMPRESSION_RUN
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COMPRESSION_RUN_ITEM
import io.projectmagnest.core.content.application.port.CompressionRunRepository
import io.projectmagnest.core.content.domain.CompressionRun
import io.projectmagnest.core.content.domain.RunItemState
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

/** Runs of compressing several images (`content.compression_run`, `compression_run_item`, CORE-COMP-4). */
@Repository
class JooqCompressionRunRepository(
    private val dsl: DSLContext,
) : CompressionRunRepository {
    override fun create(
        id: UUID,
        owner: UUID,
        startedAt: Instant,
        items: List<UUID>,
    ) {
        dsl.transaction { config ->
            val tx = config.dsl()
            tx
                .insertInto(COMPRESSION_RUN)
                .set(COMPRESSION_RUN.ID, id)
                .set(COMPRESSION_RUN.OWNER_ID, owner)
                .set(COMPRESSION_RUN.STARTED_AT, startedAt.utc())
                .execute()
            if (items.isNotEmpty()) {
                val insert =
                    tx.insertInto(
                        COMPRESSION_RUN_ITEM,
                        COMPRESSION_RUN_ITEM.RUN_ID,
                        COMPRESSION_RUN_ITEM.ITEM_ID,
                        COMPRESSION_RUN_ITEM.POSITION,
                    )
                items.foldIndexed(insert) { index, step, item -> step.values(id, item, index) }.execute()
            }
        }
    }

    override fun ownerOfRunning(id: UUID): UUID? =
        dsl
            .select(COMPRESSION_RUN.OWNER_ID)
            .from(COMPRESSION_RUN)
            .where(COMPRESSION_RUN.ID.eq(id))
            .and(COMPRESSION_RUN.FINISHED_AT.isNull)
            .fetchOne(COMPRESSION_RUN.OWNER_ID)

    override fun nextPending(id: UUID): UUID? =
        dsl
            .select(COMPRESSION_RUN_ITEM.ITEM_ID)
            .from(COMPRESSION_RUN_ITEM)
            .where(COMPRESSION_RUN_ITEM.RUN_ID.eq(id))
            .and(COMPRESSION_RUN_ITEM.STATE.eq(RunItemState.PENDING.stored))
            .orderBy(COMPRESSION_RUN_ITEM.POSITION)
            .limit(1)
            .fetchOne(COMPRESSION_RUN_ITEM.ITEM_ID)

    override fun record(
        id: UUID,
        item: UUID,
        state: RunItemState,
        freedBytes: Long,
    ) {
        dsl
            .update(COMPRESSION_RUN_ITEM)
            .set(COMPRESSION_RUN_ITEM.STATE, state.stored)
            .set(COMPRESSION_RUN_ITEM.FREED_BYTES, freedBytes)
            .where(COMPRESSION_RUN_ITEM.RUN_ID.eq(id))
            .and(COMPRESSION_RUN_ITEM.ITEM_ID.eq(item))
            .and(COMPRESSION_RUN_ITEM.STATE.eq(RunItemState.PENDING.stored))
            .execute()
    }

    override fun finishIfDone(
        id: UUID,
        at: Instant,
    ): Boolean =
        dsl
            .update(COMPRESSION_RUN)
            .set(COMPRESSION_RUN.FINISHED_AT, at.utc())
            .where(COMPRESSION_RUN.ID.eq(id))
            .and(COMPRESSION_RUN.FINISHED_AT.isNull)
            .andNotExists(
                dsl
                    .selectOne()
                    .from(COMPRESSION_RUN_ITEM)
                    .where(COMPRESSION_RUN_ITEM.RUN_ID.eq(id))
                    .and(COMPRESSION_RUN_ITEM.STATE.eq(RunItemState.PENDING.stored)),
            ).execute() == 1

    override fun find(
        owner: UUID,
        id: UUID,
    ): CompressionRun? =
        dsl.selectRuns(COMPRESSION_RUN.ID.eq(id).and(COMPRESSION_RUN.OWNER_ID.eq(owner)), 1).firstOrNull()

    override fun ofOwner(
        owner: UUID,
        limit: Int,
    ): List<CompressionRun> = dsl.selectRuns(COMPRESSION_RUN.OWNER_ID.eq(owner), limit)

    override fun removeFinished(
        owner: UUID,
        id: UUID,
    ): Boolean =
        dsl
            .deleteFrom(COMPRESSION_RUN)
            .where(COMPRESSION_RUN.ID.eq(id))
            .and(COMPRESSION_RUN.OWNER_ID.eq(owner))
            .and(COMPRESSION_RUN.FINISHED_AT.isNotNull)
            .execute() == 1

    override fun running(): List<UUID> =
        dsl
            .select(COMPRESSION_RUN.ID)
            .from(COMPRESSION_RUN)
            .where(COMPRESSION_RUN.FINISHED_AT.isNull)
            .orderBy(COMPRESSION_RUN.STARTED_AT)
            .fetch(COMPRESSION_RUN.ID)
            .filterNotNull()
}
