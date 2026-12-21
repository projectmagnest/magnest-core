package io.projectmagnest.core.setup.adapter.outbound.persistence

import io.projectmagnest.core.setup.adapter.outbound.persistence.jooq.tables.records.InstallationRecord
import io.projectmagnest.core.setup.adapter.outbound.persistence.jooq.tables.references.INSTALLATION
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.SecretKeyCheck
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.ZoneOffset

@Repository
class JooqInstallationRepository(
    private val dsl: DSLContext,
) : InstallationRepository {
    override fun find(): Installation? = dsl.selectFrom(INSTALLATION).fetchOne()?.toDomain()

    @Transactional
    override fun saveIfAbsent(installation: Installation): Installation {
        dsl
            .insertInto(INSTALLATION)
            .set(INSTALLATION.ID, installation.id)
            .set(INSTALLATION.FIRST_STARTED_AT, installation.firstStartedAt.atOffset(ZoneOffset.UTC))
            .set(INSTALLATION.SECRET_KEY_CHECK, installation.secretKeyCheck?.bytes())
            .set(INSTALLATION.IDENTITY_PUBLIC_KEY, installation.identityPublicKey)
            .onConflictDoNothing()
            .execute()
        return checkNotNull(find()) { "The installation row must exist after saving it" }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    override fun lockForSetup(): Installation? =
        dsl
            .selectFrom(INSTALLATION)
            .forUpdate()
            .fetchOne()
            ?.toDomain()

    @Transactional(propagation = Propagation.MANDATORY)
    override fun markSetupCompleted(at: Instant) {
        dsl.update(INSTALLATION).set(INSTALLATION.SETUP_COMPLETED_AT, at.atOffset(ZoneOffset.UTC)).execute()
    }

    @Transactional
    override fun saveSecretKeyCheck(check: SecretKeyCheck) {
        dsl.update(INSTALLATION).set(INSTALLATION.SECRET_KEY_CHECK, check.bytes()).execute()
    }

    @Transactional
    override fun saveIdentityPublicKey(publicKey: ByteArray) {
        dsl.update(INSTALLATION).set(INSTALLATION.IDENTITY_PUBLIC_KEY, publicKey).execute()
    }

    private fun InstallationRecord.toDomain() =
        Installation(
            id = id,
            firstStartedAt = firstStartedAt.toInstant(),
            setupCompletedAt = setupCompletedAt?.toInstant(),
            secretKeyCheck = secretKeyCheck?.let(::SecretKeyCheck),
            identityPublicKey = identityPublicKey,
        )
}
