package io.projectmagnest.core.updates.adapter.outbound.persistence

import io.projectmagnest.core.updates.adapter.outbound.persistence.jooq.tables.references.CHECK_STATE
import io.projectmagnest.core.updates.adapter.outbound.persistence.jooq.tables.references.DISMISSAL
import io.projectmagnest.core.updates.adapter.outbound.persistence.jooq.tables.references.RELEASE
import io.projectmagnest.core.updates.application.port.UpdateChecks
import io.projectmagnest.core.updates.domain.CheckState
import io.projectmagnest.core.updates.domain.Release
import io.projectmagnest.core.updates.domain.Version
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

/** The check state, the releases and the dismissals in the `updates` schema. */
@Repository
class JooqUpdateChecks(
    private val dsl: DSLContext,
) : UpdateChecks {
    override fun checkState(): CheckState =
        dsl.selectFrom(CHECK_STATE).fetchSingle().let {
            CheckState(it.checkEnabled!!, it.lastCheckedAt?.toInstant(), it.lastCheckFailed!!)
        }

    override fun changeCheckEnabled(enabled: Boolean) {
        dsl.update(CHECK_STATE).set(CHECK_STATE.CHECK_ENABLED, enabled).execute()
    }

    @Transactional
    override fun recordCheck(
        at: Instant,
        releases: List<Release>,
    ) {
        dsl.deleteFrom(RELEASE).execute()
        releases.forEach { release ->
            dsl
                .insertInto(RELEASE)
                .set(RELEASE.VERSION, release.version.toString())
                .set(RELEASE.PUBLISHED_AT, release.publishedAt?.let(::utc))
                .set(RELEASE.NOTES, release.notes)
                .onConflictDoNothing()
                .execute()
        }
        dsl
            .update(CHECK_STATE)
            .set(CHECK_STATE.LAST_CHECKED_AT, utc(at))
            .set(CHECK_STATE.LAST_CHECK_FAILED, false)
            .execute()
    }

    override fun recordFailedCheck(at: Instant) {
        dsl
            .update(CHECK_STATE)
            .set(CHECK_STATE.LAST_CHECKED_AT, utc(at))
            .set(CHECK_STATE.LAST_CHECK_FAILED, true)
            .execute()
    }

    override fun releases(): List<Release> =
        dsl.selectFrom(RELEASE).fetch().mapNotNull { record ->
            Version.parseOrNull(record.version)?.let { Release(it, record.publishedAt?.toInstant(), record.notes) }
        }

    override fun dismissedVersion(userId: UUID): String? =
        dsl
            .select(DISMISSAL.VERSION)
            .from(DISMISSAL)
            .where(DISMISSAL.USER_ID.eq(userId))
            .fetchOne(DISMISSAL.VERSION)

    override fun dismiss(
        userId: UUID,
        version: String,
        at: Instant,
    ) {
        dsl
            .insertInto(DISMISSAL)
            .set(DISMISSAL.USER_ID, userId)
            .set(DISMISSAL.VERSION, version)
            .set(DISMISSAL.DISMISSED_AT, utc(at))
            .onConflict(DISMISSAL.USER_ID)
            .doUpdate()
            .set(DISMISSAL.VERSION, version)
            .set(DISMISSAL.DISMISSED_AT, utc(at))
            .execute()
    }

    private fun utc(instant: Instant): OffsetDateTime = instant.atOffset(ZoneOffset.UTC)
}
