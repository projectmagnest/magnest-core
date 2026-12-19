package io.projectmagnest.core.auth.domain

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Tag("CORE-AUTH-3")
class WebSessionTest {
    private val lastUsed = Instant.parse("2026-12-01T10:00:00Z")
    private val session =
        WebSession(UUID.randomUUID(), UUID.randomUUID(), SessionToken.generate().hash(), null, lastUsed, lastUsed)

    @Test
    fun `a browser stays signed in for 30 days without use`() {
        session.isExpired(lastUsed.plus(Duration.ofDays(30)).minusSeconds(1)) shouldBe false
        session.isExpired(lastUsed.plus(Duration.ofDays(30))) shouldBe true
    }

    @Test
    fun `use is recorded at most once a minute`() {
        session.shouldRecordUse(lastUsed.plusSeconds(59)) shouldBe false
        session.shouldRecordUse(lastUsed.plusSeconds(60)) shouldBe true
    }

    @Test
    fun `the browser name is trimmed and shortened`() {
        WebSession.browserOf("  ") shouldBe null
        WebSession.browserOf(" Firefox ") shouldBe "Firefox"
        WebSession.browserOf("x".repeat(500))!!.length shouldBe 200
    }
}
