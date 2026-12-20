package io.projectmagnest.core.users.adapter.outbound.persistence

import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.ACCOUNT_NOTICE
import io.projectmagnest.core.users.api.AccountNotice
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.AccountNoticeRepository
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JooqAccountNoticeRepository(
    private val dsl: DSLContext,
) : AccountNoticeRepository {
    override fun insert(
        id: UUID,
        userId: UserId,
        kind: AccountNoticeKind,
        createdAt: Instant,
    ) {
        dsl
            .insertInto(ACCOUNT_NOTICE)
            .set(ACCOUNT_NOTICE.ID, id)
            .set(ACCOUNT_NOTICE.USER_ID, userId.value)
            .set(ACCOUNT_NOTICE.KIND, kind.dbValue())
            .set(ACCOUNT_NOTICE.CREATED_AT, createdAt.atOffset(ZoneOffset.UTC))
            .execute()
    }

    override fun findOpen(userId: UserId): List<AccountNotice> =
        dsl
            .select(ACCOUNT_NOTICE.ID, ACCOUNT_NOTICE.KIND)
            .from(ACCOUNT_NOTICE)
            .where(ACCOUNT_NOTICE.USER_ID.eq(userId.value))
            .and(ACCOUNT_NOTICE.SEEN_AT.isNull)
            .orderBy(ACCOUNT_NOTICE.CREATED_AT)
            .fetch { AccountNotice(it.value1()!!, kindOf(it.value2()!!)) }

    override fun markSeen(
        userId: UserId,
        noticeId: UUID,
        now: Instant,
    ) {
        dsl
            .update(ACCOUNT_NOTICE)
            .set(ACCOUNT_NOTICE.SEEN_AT, now.atOffset(ZoneOffset.UTC))
            .where(ACCOUNT_NOTICE.ID.eq(noticeId))
            .and(ACCOUNT_NOTICE.USER_ID.eq(userId.value))
            .and(ACCOUNT_NOTICE.SEEN_AT.isNull)
            .execute()
    }

    private fun AccountNoticeKind.dbValue(): String = name.lowercase().replace('_', '-')

    private fun kindOf(value: String): AccountNoticeKind =
        AccountNoticeKind.valueOf(value.uppercase().replace('-', '_'))
}
