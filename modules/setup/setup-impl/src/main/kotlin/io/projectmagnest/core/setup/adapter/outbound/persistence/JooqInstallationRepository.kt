package io.projectmagnest.core.setup.adapter.outbound.persistence

import io.projectmagnest.core.setup.adapter.outbound.persistence.jooq.tables.references.INSTALLATION
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.domain.Installation
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.ZoneOffset

@Repository
class JooqInstallationRepository(
    private val dsl: DSLContext,
) : InstallationRepository {
    override fun find(): Installation? =
        dsl.selectFrom(INSTALLATION).fetchOne()?.let { record ->
            Installation(id = record.id, firstStartedAt = record.firstStartedAt.toInstant())
        }

    @Transactional
    override fun saveIfAbsent(installation: Installation): Installation {
        dsl
            .insertInto(INSTALLATION)
            .set(INSTALLATION.ID, installation.id)
            .set(INSTALLATION.FIRST_STARTED_AT, installation.firstStartedAt.atOffset(ZoneOffset.UTC))
            .onConflictDoNothing()
            .execute()
        return checkNotNull(find()) { "The installation row must exist after saving it" }
    }
}
