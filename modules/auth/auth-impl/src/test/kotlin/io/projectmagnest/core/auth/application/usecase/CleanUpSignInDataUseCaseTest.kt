package io.projectmagnest.core.auth.application.usecase

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.PendingSignIn
import io.projectmagnest.core.auth.domain.SessionToken
import io.projectmagnest.core.auth.domain.WebSession
import io.projectmagnest.core.common.throttle.FailedAttempts
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class CleanUpSignInDataUseCaseTest {
    private val now = Instant.parse("2026-12-20T03:30:00Z")
    private val sessions = InMemoryWebSessionRepository()
    private val failedSignIns = InMemoryFailedSignInStore()
    private val pendingSignIns = InMemoryPendingSignInRepository()
    private val tokens = InMemoryAccessTokenRepository()
    private val codes = InMemoryAuthorizationCodeRepository()
    private val useCase =
        CleanUpSignInDataUseCase(sessions, failedSignIns, pendingSignIns, tokens, codes, MutableClock(now))

    @Test
    fun `removes sessions unused for 30 days, counts idle for a day and expired password steps`() {
        // given
        session(lastUsed = now.minus(Duration.ofDays(31)))
        session(lastUsed = now.minus(Duration.ofDays(29)))
        failedSignIns.save(
            LoginKey.forUnknownLogin("old"),
            "a",
            FailedAttempts(3, null),
            now.minus(Duration.ofHours(25)),
        )
        failedSignIns.save(
            LoginKey.forUnknownLogin("new"),
            "a",
            FailedAttempts(3, null),
            now.minus(Duration.ofHours(1)),
        )
        pending(expiresAt = now.minusSeconds(1))
        pending(expiresAt = now.plusSeconds(60))

        // when
        val result = useCase.execute()

        // then
        result shouldBe CleanUpResult(sessionsRemoved = 1, failedSignInsRemoved = 1, pendingSignInsRemoved = 1)
        sessions.sessions.size shouldBe 1
        failedSignIns.rows.size shouldBe 1
        pendingSignIns.rows.size shouldBe 1
    }

    private fun pending(expiresAt: Instant) =
        pendingSignIns.insert(
            PendingSignIn(UUID.randomUUID(), UUID.randomUUID(), SessionToken.generate().hash(), now, expiresAt),
        )

    private fun session(lastUsed: Instant) =
        sessions.insert(
            WebSession(UUID.randomUUID(), UUID.randomUUID(), SessionToken.generate().hash(), null, lastUsed, lastUsed),
        )
}
