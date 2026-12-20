package io.projectmagnest.core.content

import io.projectmagnest.core.users.api.AccountPrincipal
import io.projectmagnest.core.users.api.UserId
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication
import org.springframework.stereotype.Component
import org.springframework.test.web.servlet.request.RequestPostProcessor
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/** The principal auth would put into the security context; auth is not part of content's component tests. */
data class TestAccount(
    override val userId: UserId,
    override val isAdmin: Boolean = false,
) : AccountPrincipal

/** Signs a MockMvc request in as the member [user], or as an admin with [admin]. */
fun signedInAs(
    user: UUID,
    admin: Boolean = false,
): RequestPostProcessor =
    authentication(
        UsernamePasswordAuthenticationToken.authenticated(
            TestAccount(UserId(user), isAdmin = admin),
            null,
            listOfNotNull(SimpleGrantedAuthority("ROLE_MEMBER"), SimpleGrantedAuthority("ROLE_ADMIN").takeIf { admin }),
        ),
    )

/** A clock tests move forward; it starts at 1 Dec 2026, 10:00 UTC. Replaces the server's clock. */
@Component
class TestClock(
    var now: Instant = START,
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = now

    fun advance(duration: Duration = Duration.ofSeconds(1)) {
        now = now.plus(duration)
    }

    fun reset() {
        now = START
    }

    companion object {
        val START: Instant = Instant.parse("2026-12-01T10:00:00Z")
    }
}
