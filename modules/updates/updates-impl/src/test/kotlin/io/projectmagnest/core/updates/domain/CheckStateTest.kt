package io.projectmagnest.core.updates.domain

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant

@Tag("CORE-UPD-2")
class CheckStateTest {
    private val now = Instant.parse("2026-12-25T12:00:00Z")

    @Test
    fun `checks once a day while on`() {
        CheckState(true, null, false).isDue(now) shouldBe true
        CheckState(true, now.minusSeconds(86_399), false).isDue(now) shouldBe false
        CheckState(true, now.minusSeconds(86_400), true).isDue(now) shouldBe true
        CheckState(false, null, false).isDue(now) shouldBe false
    }
}
