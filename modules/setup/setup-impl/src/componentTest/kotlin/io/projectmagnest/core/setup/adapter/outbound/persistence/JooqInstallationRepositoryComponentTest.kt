package io.projectmagnest.core.setup.adapter.outbound.persistence

import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.ServerSecretKey
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@ComponentTest
@Tag("CORE-START-1")
class JooqInstallationRepositoryComponentTest(
    @Autowired private val repository: JooqInstallationRepository,
    @Autowired private val serverSecretKey: ServerSecretKey,
) {
    @Test
    fun `the first start records the check of the server's secret key, and it can be replaced`() {
        // given: FirstStartRecorder has run when the context started
        repository.find()?.secretKeyCheck shouldBe serverSecretKey.check()
        val other = ServerSecretKey.generate().check()

        try {
            // when
            repository.saveSecretKeyCheck(other)

            // then
            repository.find()?.secretKeyCheck shouldBe other
        } finally {
            repository.saveSecretKeyCheck(serverSecretKey.check())
        }
    }

    @Test
    fun `the installation is recorded on start and never replaced`() {
        // given: FirstStartRecorder has run when the context started
        val recorded = repository.find().shouldNotBeNull()

        // when
        val result =
            repository.saveIfAbsent(
                Installation(UUID.randomUUID(), Instant.now().truncatedTo(ChronoUnit.MICROS)),
            )

        // then
        result shouldBe recorded
        repository.find() shouldBe recorded
    }
}
