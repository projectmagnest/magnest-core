package io.projectmagnest.core.updates.adapter.outbound.persistence

import io.projectmagnest.core.updates.adapter.outbound.persistence.jooq.tables.records.RunRecord
import io.projectmagnest.core.updates.adapter.outbound.persistence.jooq.tables.references.RUN
import io.projectmagnest.core.updates.application.port.UpdateRuns
import io.projectmagnest.core.updates.domain.UpdateRun
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** `updates.run`. */
@Repository
class JooqUpdateRuns(
    private val dsl: DSLContext,
) : UpdateRuns {
    /** The partial unique index `run_one_unfinished` turns a second unfinished run into a conflict: no row. */
    override fun insertRun(run: UpdateRun): Boolean =
        dsl
            .insertInto(RUN)
            .set(record(run))
            .onConflictDoNothing()
            .execute() == 1

    override fun saveRun(run: UpdateRun) {
        dsl
            .update(RUN)
            .set(record(run))
            .where(RUN.ID.eq(run.id))
            .execute()
    }

    override fun unfinishedRun(): UpdateRun? = dsl.selectFrom(RUN).where(RUN.FINISHED_AT.isNull).fetchOne(::toRun)

    override fun latestRun(): UpdateRun? =
        dsl
            .selectFrom(RUN)
            .orderBy(RUN.STARTED_AT.desc(), RUN.ID.desc())
            .limit(1)
            .fetchOne(::toRun)

    private fun record(run: UpdateRun) =
        dsl.newRecord(RUN).apply {
            id = run.id
            fromVersion = run.from
            toVersion = run.to
            startedBy = run.startedBy
            startedAt = utc(run.startedAt)
            state = run.state.name.lowercase()
            errorCode = run.errorCode
            details = run.details.takeIf { it.isNotEmpty() }?.joinToString("\n")
            copyId = run.copyId
            finishedAt = run.finishedAt?.let(::utc)
        }

    private fun toRun(record: RunRecord) =
        UpdateRun(
            id = record.id,
            from = record.fromVersion,
            to = record.toVersion,
            startedBy = record.startedBy,
            startedAt = record.startedAt.toInstant(),
            state = UpdateRun.State.valueOf(record.state.uppercase()),
            errorCode = record.errorCode,
            details = record.details?.lines() ?: emptyList(),
            copyId = record.copyId,
            finishedAt = record.finishedAt?.toInstant(),
        )

    private fun utc(instant: Instant): OffsetDateTime = instant.atOffset(ZoneOffset.UTC)
}
