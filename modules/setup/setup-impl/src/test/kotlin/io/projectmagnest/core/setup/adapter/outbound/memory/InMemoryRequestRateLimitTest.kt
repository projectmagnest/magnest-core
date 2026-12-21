package io.projectmagnest.core.setup.adapter.outbound.memory

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

@Tag("EXT-CONN-4")
class InMemoryRequestRateLimitTest {
    private var now = Instant.parse("2026-12-21T10:00:00Z")
    private val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: java.time.ZoneId?) = this

            override fun instant() = now
        }
    private val limit = InMemoryRequestRateLimit(clock)

    @Test
    fun `60 requests a minute per address, then a wait until the minute is over`() {
        repeat(60) { limit.acquire("192.0.2.1") shouldBe null }
        now = now.plusSeconds(20)

        limit.acquire("192.0.2.1") shouldBe Duration.ofSeconds(40)
        limit.acquire("192.0.2.2") shouldBe null

        now = now.plusSeconds(40)
        limit.acquire("192.0.2.1") shouldBe null
    }
}
