package io.projectmagnest.core.setup.adapter.outbound.memory

import io.projectmagnest.core.common.throttle.FailedAttempts
import io.projectmagnest.core.setup.application.port.SetupAttemptStore
import org.springframework.stereotype.Component
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap

/**
 * Wrong setup codes per address, in memory. Bounded: when full, entries that no longer block anyone are dropped,
 * so that many addresses cannot fill the memory.
 */
@Component
class InMemorySetupAttemptStore(
    private val clock: Clock,
) : SetupAttemptStore {
    private val attempts = ConcurrentHashMap<String, FailedAttempts>()

    override fun get(addressKey: String): FailedAttempts = attempts[addressKey] ?: FailedAttempts.NONE

    override fun put(
        addressKey: String,
        attempts: FailedAttempts,
    ) {
        if (this.attempts.size >= MAX_ENTRIES) dropUnblocked()
        this.attempts[addressKey] = attempts
    }

    override fun remove(addressKey: String) {
        attempts.remove(addressKey)
    }

    private fun dropUnblocked() {
        val now = clock.instant()
        attempts.entries.removeIf { it.value.waitLeft(now) == null }
    }

    private companion object {
        const val MAX_ENTRIES = 10_000
    }
}
