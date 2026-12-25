package io.projectmagnest.core.auth.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.api.AppScope
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Tag("CORE-AUTH-7")
class ConnectRequestTest {
    private val valid =
        RawConnectRequest(
            clientId = "magnest-browser-extension",
            redirectUri = "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected",
            codeChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            codeChallengeMethod = "S256",
            scope = "images:write collections:read",
            state = "state-1",
            platform = "Chrome",
        )

    @Test
    fun `a request of the extension names the app and its permissions in a fixed order`() {
        // when
        val request = ConnectRequest.parse(valid)

        // then
        request.appName shouldBe "Magnest for Chrome"
        request.platform shouldBe "chrome"
        request.client.kind shouldBe AppKind.EXTENSION
        request.orderedScopes shouldBe listOf(AppScope.COLLECTIONS_READ, AppScope.IMAGES_WRITE)
        ConnectRequest.parse(valid.copy(platform = "edge")).appName shouldBe "Magnest for Edge"
    }

    @Test
    fun `an unknown client is refused`() {
        shouldThrow<ClientUnknownException> { ConnectRequest.parse(valid.copy(clientId = "other-app")) }
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "http://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/",
            "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org.evil.example/",
            "https://evil.example/abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/",
            "https://abcdefghijklmnopabcdefghijklmnoq.chromiumapp.org/",
            "https://ABCDEFGHIJKLMNOPABCDEFGHIJKLMNOP.chromiumapp.org/",
            "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org:8443/",
            "https://user@abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/",
            "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/#fragment",
            "not a uri",
        ],
    )
    fun `redirect URIs other than an extension's chromiumapp address are refused`(redirectUri: String) {
        shouldThrow<RedirectUriInvalidException> { ConnectRequest.parse(valid.copy(redirectUri = redirectUri)) }
    }

    @Test
    fun `PKCE with S256 is required`() {
        shouldThrow<PkceRequiredException> { ConnectRequest.parse(valid.copy(codeChallengeMethod = "plain")) }
        shouldThrow<PkceRequiredException> { ConnectRequest.parse(valid.copy(codeChallenge = "")) }
        shouldThrow<PkceRequiredException> { ConnectRequest.parse(valid.copy(codeChallenge = "short")) }
    }

    @Test
    fun `unknown or no permissions are refused, admin features cannot be asked for`() {
        shouldThrow<ScopeInvalidException> { ConnectRequest.parse(valid.copy(scope = "")) }
        shouldThrow<ScopeInvalidException> { ConnectRequest.parse(valid.copy(scope = "images:write admin")) }
    }

    @Test
    fun `an unknown platform or a too long state is refused`() {
        shouldThrow<PlatformUnknownException> { ConnectRequest.parse(valid.copy(platform = "netscape")) }
        shouldThrow<ConnectRequestInvalidException> { ConnectRequest.parse(valid.copy(state = "x".repeat(513))) }
    }

    @Test
    fun `scopes are stored as names separated by spaces`() {
        Scopes.format(setOf(AppScope.IMAGES_WRITE, AppScope.COLLECTIONS_READ)) shouldBe "collections:read images:write"
        Scopes.parse("collections:read images:write") shouldBe setOf(AppScope.COLLECTIONS_READ, AppScope.IMAGES_WRITE)
        Scopes.parse("images:write library:read library:write") shouldBe
            setOf(AppScope.IMAGES_WRITE, AppScope.LIBRARY_READ, AppScope.LIBRARY_WRITE)
    }

    @Test
    fun `PKCE verifies the RFC 7636 example and nothing else`() {
        val challenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        Pkce.verifies("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk", challenge) shouldBe true
        Pkce.verifies("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXl", challenge) shouldBe false
        Pkce.verifies("too-short", challenge) shouldBe false
    }

    @Test
    fun `an app token has a prefix, 256 random bits and only its hash is kept`() {
        // when
        val secret = AppTokenSecret.generate()

        // then
        secret.value.length shouldBe 47
        secret.value.startsWith("mgn_") shouldBe true
        AppTokenSecret.parse(secret.value)?.hash() shouldBe secret.hash()
        AppTokenSecret.parse("mgn_short") shouldBe null
        AppTokenSecret.parse(secret.value.removePrefix("mgn_")) shouldBe null
        secret.toString() shouldBe "AppTokenSecret(***)"
    }

    @Test
    fun `a token ends after 90 days without use`() {
        // given
        val used = Instant.parse("2026-12-01T00:00:00Z")
        val token =
            AccessToken(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AppClient.BROWSER_EXTENSION,
                "chrome",
                AppScope.entries.toSet(),
                AppTokenSecret.generate().hash(),
                used,
                used,
            )

        // then
        token.isExpired(used.plus(Duration.ofDays(90)).minusSeconds(1)) shouldBe false
        token.isExpired(used.plus(Duration.ofDays(90))) shouldBe true
        token.appName shouldBe "Magnest for Chrome"
    }
}
