package io.projectmagnest.core.auth.adapter.outbound.persistence

import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.records.SecondFactorRecord
import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.references.SECOND_FACTOR
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.domain.SecondFactor
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JooqSecondFactorRepository(
    private val dsl: DSLContext,
) : SecondFactorRepository {
    override fun find(userId: UUID): SecondFactor? =
        dsl
            .selectFrom(SECOND_FACTOR)
            .where(SECOND_FACTOR.USER_ID.eq(userId))
            .fetchOne()
            ?.toDomain()

    @Transactional(propagation = Propagation.MANDATORY)
    override fun lock(userId: UUID): SecondFactor? =
        dsl
            .selectFrom(SECOND_FACTOR)
            .where(SECOND_FACTOR.USER_ID.eq(userId))
            .forUpdate()
            .fetchOne()
            ?.toDomain()

    override fun save(secondFactor: SecondFactor) {
        val enabledAt = secondFactor.enabledAt?.atOffset(ZoneOffset.UTC)
        dsl
            .insertInto(SECOND_FACTOR)
            .set(SECOND_FACTOR.USER_ID, secondFactor.userId)
            .set(SECOND_FACTOR.SECRET_ENCRYPTED, secondFactor.encryptedSecret)
            .set(SECOND_FACTOR.ENABLED_AT, enabledAt)
            .set(SECOND_FACTOR.LAST_STEP, secondFactor.lastUsedStep)
            .set(SECOND_FACTOR.CREATED_AT, secondFactor.createdAt.atOffset(ZoneOffset.UTC))
            .onConflict(SECOND_FACTOR.USER_ID)
            .doUpdate()
            .set(SECOND_FACTOR.SECRET_ENCRYPTED, secondFactor.encryptedSecret)
            .set(SECOND_FACTOR.ENABLED_AT, enabledAt)
            .set(SECOND_FACTOR.LAST_STEP, secondFactor.lastUsedStep)
            .set(SECOND_FACTOR.CREATED_AT, secondFactor.createdAt.atOffset(ZoneOffset.UTC))
            .execute()
    }

    override fun delete(userId: UUID) {
        dsl.deleteFrom(SECOND_FACTOR).where(SECOND_FACTOR.USER_ID.eq(userId)).execute()
    }

    override fun enabledSince(userIds: Collection<UUID>): Map<UUID, Instant> =
        if (userIds.isEmpty()) {
            emptyMap()
        } else {
            dsl
                .select(SECOND_FACTOR.USER_ID, SECOND_FACTOR.ENABLED_AT)
                .from(SECOND_FACTOR)
                .where(SECOND_FACTOR.USER_ID.`in`(userIds))
                .and(SECOND_FACTOR.ENABLED_AT.isNotNull)
                .fetch()
                .associate { it.value1()!! to it.value2()!!.toInstant() }
        }

    private fun SecondFactorRecord.toDomain() =
        SecondFactor(
            userId = userId,
            encryptedSecret = secretEncrypted,
            enabledAt = enabledAt?.toInstant(),
            lastUsedStep = lastStep,
            createdAt = createdAt.toInstant(),
        )
}
