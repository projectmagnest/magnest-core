package io.projectmagnest.core.auth.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.api.AppScope
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@Tag("CORE-AUTH-13")
class AndroidConnectRequestTest {
    private val android =
        RawConnectRequest(
            clientId = "magnest-android",
            redirectUri = "io.projectmagnest.android:/connected",
            codeChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            codeChallengeMethod = "S256",
            scope = "library:write images:write library:read",
            state = "state-1",
            platform = "android",
        )
    private val extension =
        android.copy(
            clientId = "magnest-browser-extension",
            redirectUri = "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected",
            scope = "collections:read images:write",
            platform = "chrome",
        )

    @Test
    fun `the Android app is a known app named Magnest for Android with its wider permissions`() {
        // when
        val request = ConnectRequest.parse(android)

        // then
        request.client shouldBe AppClient.ANDROID_APP
        request.client.kind shouldBe AppKind.APP
        request.appName shouldBe "Magnest for Android"
        request.platform shouldBe "android"
        request.orderedScopes shouldBe listOf(AppScope.IMAGES_WRITE, AppScope.LIBRARY_READ, AppScope.LIBRARY_WRITE)
        ConnectRequest.parse(android.copy(scope = "collections:read")).scopes shouldBe setOf(AppScope.COLLECTIONS_READ)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "io.projectmagnest.android:/connected/",
            "io.projectmagnest.android:/other",
            "io.projectmagnest.android:/connected?next=x",
            "io.projectmagnest.android:/connected#x",
            "io.projectmagnest.android://connected",
            "io.projectmagnest.android.evil:/connected",
            "IO.PROJECTMAGNEST.ANDROID:/connected",
            "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected",
            "https://example.com/connected",
        ],
    )
    fun `the Android app gets only its own return address`(redirectUri: String) {
        shouldThrow<RedirectUriInvalidException> { ConnectRequest.parse(android.copy(redirectUri = redirectUri)) }
    }

    @Test
    fun `the extension cannot use the Android app's return address`() {
        shouldThrow<RedirectUriInvalidException> {
            ConnectRequest.parse(extension.copy(redirectUri = AppClient.ANDROID_REDIRECT_URI))
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["library:read", "library:write", "collections:read images:write library:read"])
    fun `the extension cannot ask for the Android app's permissions`(scope: String) {
        shouldThrow<ScopeInvalidException> { ConnectRequest.parse(extension.copy(scope = scope)) }
    }

    @Test
    fun `the extension keeps its two permissions`() {
        ConnectRequest.parse(extension).orderedScopes shouldBe
            listOf(AppScope.COLLECTIONS_READ, AppScope.IMAGES_WRITE)
    }

    @Test
    fun `the Android app cannot ask for unknown permissions or another platform`() {
        shouldThrow<ScopeInvalidException> { ConnectRequest.parse(android.copy(scope = "library:read admin")) }
        shouldThrow<ScopeInvalidException> { ConnectRequest.parse(android.copy(scope = "library:delete")) }
        shouldThrow<PlatformUnknownException> { ConnectRequest.parse(android.copy(platform = "ios")) }
        shouldThrow<PlatformUnknownException> { ConnectRequest.parse(android.copy(platform = "chrome")) }
        shouldThrow<PlatformUnknownException> { ConnectRequest.parse(extension.copy(platform = "android")) }
    }
}
