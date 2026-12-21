package io.projectmagnest.core.auth.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.auth.api.AppScope
import io.projectmagnest.core.auth.application.port.UserActivity
import io.projectmagnest.core.auth.domain.CodeInvalidException
import io.projectmagnest.core.auth.domain.DeviceKind
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.auth.domain.RawConnectRequest
import io.projectmagnest.core.auth.domain.TooManySignInAttemptsException
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.URLDecoder
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Tag("CORE-AUTH-7")
class AppTokenUseCasesTest {
    private val start = Instant.parse("2026-12-21T10:00:00Z")
    private val clock = MutableClock(start)
    private val codes = InMemoryAuthorizationCodeRepository()
    private val tokens = InMemoryAccessTokenRepository()
    private val sessions = InMemoryWebSessionRepository()
    private val pendingSignIns = InMemoryPendingSignInRepository()
    private val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.ADMIN, Role.MEMBER))
    private val activeUsers = mutableMapOf(robin.id to robin)
    private val lastUse = mutableMapOf<UserId, Instant>()
    private val activity = UserActivity { id, at -> lastUse[id] = at }
    private var httpsRequired = false
    private val attempts = CountFailedAttemptsUseCase(InMemoryFailedSignInStore(), clock)
    private val connect = ConnectAppUseCase({ httpsRequired }, codes, clock)
    private val createToken =
        CreateAppTokenUseCase({ httpsRequired }, codes, tokens, attempts, { activeUsers[it] }, activity, clock)
    private val authenticate = AuthenticateAppTokenUseCase(tokens, { activeUsers[it] }, activity, clock)
    private val signOut = signOutEverywhere(sessions, pendingSignIns, tokens, codes)
    private val devices = ManageDevicesUseCase(sessions, tokens, signOut)

    private val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
    private val redirectUri = "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected"
    private val request =
        RawConnectRequest(
            clientId = "magnest-browser-extension",
            redirectUri = redirectUri,
            codeChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            codeChallengeMethod = "S256",
            scope = "collections:read images:write",
            state = "a state & more",
            platform = "chrome",
        )

    @Test
    fun `approving sends the browser back with a code and the state unchanged`() {
        // when
        val redirect = approve()

        // then
        redirect shouldStartWith "$redirectUri?code="
        parameters(redirect)["state"] shouldBe "a state & more"
        codes.codes.single().expiresAt shouldBe start.plusSeconds(60)
        tokens.tokens.shouldBeEmpty()
    }

    @Test
    fun `the code gives one token with the asked permissions, the device appears in the list`() {
        // when
        val created = createToken.execute(exchange(codeOf(approve())))

        // then
        created.user shouldBe robin
        created.scopes shouldBe listOf(AppScope.COLLECTIONS_READ, AppScope.IMAGES_WRITE)
        tokens.tokens.values
            .single()
            .tokenHash shouldBe created.secret.hash()
        lastUse[robin.id] shouldBe start
        val device = devices.list(robin.id.value, currentSessionId = null).single()
        device.kind shouldBe DeviceKind.EXTENSION
        device.appName shouldBe "Magnest for Chrome"
        authenticate.execute(created.secret.value)?.user shouldBe robin
    }

    @Test
    fun `a wrong verifier, another redirect URI or client, or an expired code give nothing`() {
        val code = codeOf(approve())
        shouldThrow<CodeInvalidException> { createToken.execute(exchange(code, codeVerifier = verifier.reversed())) }
        shouldThrow<CodeInvalidException> { createToken.execute(exchange(code, redirectUri = "$redirectUri/x")) }
        shouldThrow<CodeInvalidException> { createToken.execute(exchange(code, clientId = "other")) }
        shouldThrow<CodeInvalidException> { createToken.execute(exchange(code, grantType = "password")) }
        shouldThrow<CodeInvalidException> { createToken.execute(exchange("not-a-code")) }
        tokens.tokens.shouldBeEmpty()

        // when the 60 seconds are over
        clock.now = start.plusSeconds(60)

        // then
        shouldThrow<CodeInvalidException> { createToken.execute(exchange(code)) }
        tokens.tokens.shouldBeEmpty()
    }

    @Test
    fun `a code works once, and using it again ends the token it gave`() {
        // given
        val code = codeOf(approve())
        val first = createToken.execute(exchange(code))

        // when
        shouldThrow<CodeInvalidException> { createToken.execute(exchange(code)) }

        // then
        tokens.tokens.shouldBeEmpty()
        authenticate.execute(first.secret.value) shouldBe null
    }

    @Test
    fun `a disabled user gets no token`() {
        // given
        val code = codeOf(approve())
        activeUsers.clear()

        // then
        shouldThrow<CodeInvalidException> { createToken.execute(exchange(code)) }
    }

    @Test
    fun `wrong codes are slowed down per address`() {
        repeat(5) { shouldThrow<CodeInvalidException> { createToken.execute(exchange("x".repeat(43))) } }
        shouldThrow<TooManySignInAttemptsException> { createToken.execute(exchange("x".repeat(43))) }
    }

    @Test
    fun `a public server connects apps only over HTTPS`() {
        // given
        httpsRequired = true

        // then
        shouldThrow<HttpsRequiredException> { connect.check(request, secureConnection = false) }
        shouldThrow<HttpsRequiredException> {
            connect.approve(ApproveConnectionCommand(request, robin.id.value, secureConnection = false))
        }
        shouldThrow<HttpsRequiredException> { createToken.execute(exchange("x".repeat(43), secure = false)) }
        connect.check(request, secureConnection = true).appName shouldBe "Magnest for Chrome"
    }

    @Test
    fun `a token ends after 90 days without use, and use is recorded once a minute`() {
        // given
        val token = createToken.execute(exchange(codeOf(approve()))).secret.value

        // when
        clock.now = start.plusSeconds(30)
        authenticate.execute(token).shouldNotBeNull()

        // then
        tokens.tokens.values
            .single()
            .lastUsedAt shouldBe start
        clock.now = start.plus(Duration.ofDays(89))
        authenticate.execute(token).shouldNotBeNull()
        tokens.tokens.values
            .single()
            .lastUsedAt shouldBe clock.now
        clock.now = clock.now.plus(Duration.ofDays(90))
        authenticate.execute(token) shouldBe null
        tokens.tokens.shouldBeEmpty()
    }

    @Test
    fun `a token of a disabled user, an unknown or a malformed token does not work`() {
        // given
        val token = createToken.execute(exchange(codeOf(approve()))).secret.value

        // then
        authenticate.execute("mgn_" + "a".repeat(43)) shouldBe null
        authenticate.execute("Bearer nonsense") shouldBe null
        activeUsers.clear()
        authenticate.execute(token) shouldBe null
        tokens.tokens.shouldBeEmpty()
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `signing out a device or all others ends tokens too`() {
        // given
        val first = createToken.execute(exchange(codeOf(approve())))
        createToken.execute(exchange(codeOf(approve())))

        // when
        devices.signOut(robin.id.value, first.tokenId)

        // then
        tokens.tokens.size shouldBe 1
        devices.signOutOthers(robin.id.value, currentSessionId = null)
        tokens.tokens.shouldBeEmpty()
    }

    @Test
    fun `signing out everywhere ends tokens and open codes`() {
        // given
        createToken.execute(exchange(codeOf(approve())))
        approve()

        // when
        signOut.execute(robin.id)

        // then
        tokens.tokens.shouldBeEmpty()
        codes.codes.shouldBeEmpty()
    }

    @Test
    fun `an app signs itself out`() {
        // given
        val created = createToken.execute(exchange(codeOf(approve())))
        val own = ManageAppTokenUseCase(tokens)

        // when
        own.find(robin.id.value, created.tokenId).appName shouldBe "Magnest for Chrome"
        own.revoke(created.tokenId)
        own.revoke(created.tokenId)

        // then
        authenticate.execute(created.secret.value) shouldBe null
    }

    private fun approve(): String = connect.approve(ApproveConnectionCommand(request, robin.id.value, true))

    private fun codeOf(redirect: String): String = parameters(redirect).getValue("code")

    private fun parameters(url: String): Map<String, String> =
        URI(url).rawQuery.split('&').associate {
            val (name, value) = it.split('=')
            name to URLDecoder.decode(value, Charsets.UTF_8)
        }

    private fun exchange(
        code: String,
        codeVerifier: String = verifier,
        redirectUri: String = this.redirectUri,
        clientId: String = "magnest-browser-extension",
        grantType: String = "authorization_code",
        secure: Boolean = true,
    ) = CreateAppTokenCommand(grantType, code, redirectUri, clientId, codeVerifier, secure, "192.0.2.1")
}
