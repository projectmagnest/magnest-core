package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.common.throttle.FailedAttempts
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.application.port.SetupAttemptStore
import io.projectmagnest.core.setup.domain.Installation
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Fake ports shared by the setup use case tests (see be-testing skill: fakes over mocks). */
class InMemoryInstallationRepository(
    var stored: Installation? = null,
) : InstallationRepository {
    var locks = 0

    override fun find(): Installation? = stored

    override fun saveIfAbsent(installation: Installation): Installation = stored ?: installation.also { stored = it }

    override fun lockForSetup(): Installation? = stored.also { locks++ }

    override fun markSetupCompleted(at: Instant) {
        stored = stored?.copy(setupCompletedAt = at)
    }
}

class InMemoryAttemptStore : SetupAttemptStore {
    val attempts = mutableMapOf<String, FailedAttempts>()

    override fun get(addressKey: String): FailedAttempts = attempts[addressKey] ?: FailedAttempts.NONE

    override fun put(
        addressKey: String,
        attempts: FailedAttempts,
    ) {
        this.attempts[addressKey] = attempts
    }

    override fun remove(addressKey: String) {
        attempts.remove(addressKey)
    }
}

class MutableClock(
    var now: Instant,
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = now
}
