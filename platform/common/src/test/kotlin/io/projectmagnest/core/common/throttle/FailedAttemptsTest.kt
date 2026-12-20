package io.projectmagnest.core.common.throttle

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

@Tag("CORE-START-4")
@Tag("CORE-AUTH-2")
class FailedAttemptsTest {
    private val now = Instant.parse("2026-12-19T10:00:00Z")

    @Test
    fun `four wrong codes do not slow anyone down`() {
        val attempts = (1..4).fold(FailedAttempts.NONE) { acc, _ -> acc.afterFailure(now) }

        attempts.count shouldBe 4
        attempts.waitLeft(now).shouldBeNull()
    }

    @Test
    fun `after five wrong codes the next attempt waits 30 seconds`() {
        val attempts = (1..5).fold(FailedAttempts.NONE) { acc, _ -> acc.afterFailure(now) }

        attempts.waitLeft(now) shouldBe Duration.ofSeconds(30)
        attempts.waitLeft(now.plusSeconds(10)) shouldBe Duration.ofSeconds(20)
        attempts.waitLeft(now.plusSeconds(30)).shouldBeNull()
    }

    @Test
    fun `each further wrong code doubles the wait, up to 15 minutes`() {
        val waits =
            generateSequence(FailedAttempts.NONE) { it.afterFailure(now) }
                .drop(5)
                .take(8)
                .map { it.waitLeft(now)!!.toSeconds() }
                .toList()

        waits shouldBe listOf(30L, 60L, 120L, 240L, 480L, 900L, 900L, 900L)
    }

    @Test
    fun `the wait stays capped after very many attempts`() {
        val attempts = FailedAttempts(1000, null).afterFailure(now)

        attempts.waitLeft(now) shouldBe Duration.ofMinutes(15)
    }
}
