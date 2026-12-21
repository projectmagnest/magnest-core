package io.projectmagnest.core.setup.adapter.outbound.memory

import io.projectmagnest.core.setup.application.port.RequestRateLimit
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * At most [MAX_REQUESTS] requests per address in each minute, in memory. Bounded: when full, windows that are over
 * are dropped, so that many addresses cannot fill the memory.
 */
@Component
class InMemoryRequestRateLimit(
    private val clock: Clock,
) : RequestRateLimit {
    private val windows = ConcurrentHashMap<String, Window>()

    override fun acquire(addressKey: String): Duration? {
        val now = clock.instant()
        if (windows.size >= MAX_ENTRIES) windows.entries.removeIf { it.value.isOver(now) }
        val window =
            checkNotNull(
                windows.compute(addressKey) { _, current ->
                    if (current == null ||
                        current.isOver(now)
                    ) {
                        Window(now, 1)
                    } else {
                        current.copy(count = current.count + 1)
                    }
                },
            )
        return if (window.count > MAX_REQUESTS) Duration.between(now, window.start.plus(WINDOW)) else null
    }

    private data class Window(
        val start: Instant,
        val count: Int,
    ) {
        fun isOver(now: Instant): Boolean = !now.isBefore(start.plus(WINDOW))
    }

    private companion object {
        const val MAX_REQUESTS = 60
        const val MAX_ENTRIES = 10_000
        val WINDOW: Duration = Duration.ofMinutes(1)
    }
}
