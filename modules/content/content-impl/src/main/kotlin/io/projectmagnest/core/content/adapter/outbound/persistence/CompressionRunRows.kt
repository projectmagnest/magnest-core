package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COMPRESSION_RUN
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COMPRESSION_RUN_ITEM
import io.projectmagnest.core.content.domain.CompressionRun
import io.projectmagnest.core.content.domain.RunItemState
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL.coalesce
import org.jooq.impl.DSL.count
import org.jooq.impl.DSL.inline
import org.jooq.impl.DSL.sum
import org.jooq.impl.DSL.`val`
import org.jooq.impl.SQLDataType

// Reading compression runs with the counts of their items (CORE-COMP-4).

/** Runs with their counts, newest first. */
internal fun DSLContext.selectRuns(
    condition: Condition,
    limit: Int,
): List<CompressionRun> {
    val total = count(COMPRESSION_RUN_ITEM.ITEM_ID).`as`("total")
    val compressed = countIn(RunItemState.COMPRESSED).`as`("compressed")
    val skipped = countIn(RunItemState.SKIPPED).`as`("skipped")
    val failed = countIn(RunItemState.FAILED).`as`("failed")
    val freed = coalesce(sum(COMPRESSION_RUN_ITEM.FREED_BYTES), inline(0).cast(SQLDataType.NUMERIC)).`as`("freed")
    return select(COMPRESSION_RUN.ID, COMPRESSION_RUN.STARTED_AT, COMPRESSION_RUN.FINISHED_AT, total)
        .select(compressed, skipped, failed, freed)
        .from(COMPRESSION_RUN)
        .leftJoin(COMPRESSION_RUN_ITEM)
        .on(COMPRESSION_RUN_ITEM.RUN_ID.eq(COMPRESSION_RUN.ID))
        .where(condition)
        .groupBy(COMPRESSION_RUN.ID, COMPRESSION_RUN.STARTED_AT, COMPRESSION_RUN.FINISHED_AT)
        .orderBy(COMPRESSION_RUN.STARTED_AT.desc(), COMPRESSION_RUN.ID.desc())
        .limit(limit)
        .fetch { it.toRun(total.name, compressed.name, skipped.name, failed.name, freed.name) }
}

private fun countIn(state: RunItemState) = count().filterWhere(COMPRESSION_RUN_ITEM.STATE.eq(`val`(state.stored)))

private fun Record.toRun(vararg names: String): CompressionRun {
    val (total, compressed, skipped, failed, freed) = names
    return CompressionRun(
        id = get(COMPRESSION_RUN.ID)!!,
        startedAt = get(COMPRESSION_RUN.STARTED_AT)!!.toInstant(),
        finishedAt = get(COMPRESSION_RUN.FINISHED_AT)?.toInstant(),
        total = get(total, Int::class.java),
        compressed = get(compressed, Int::class.java),
        skipped = get(skipped, Int::class.java),
        failed = get(failed, Int::class.java),
        freedBytes = get(freed, Long::class.java),
    )
}
