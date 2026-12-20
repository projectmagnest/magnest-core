package io.projectmagnest.core.auth.domain

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@Tag("CORE-AUTH-8")
class BrowserNameTest {
    @ParameterizedTest
    @MethodSource("userAgents")
    fun `common browsers get a readable name`(
        userAgent: String,
        expected: BrowserName,
    ) {
        BrowserName.fromUserAgent(userAgent) shouldBe expected
    }

    @Test
    fun `an unknown or missing User-Agent gives no name`() {
        BrowserName.fromUserAgent(null) shouldBe BrowserName(null, null)
        BrowserName.fromUserAgent("curl/8.7.1") shouldBe BrowserName(null, null)
    }

    companion object {
        private const val WEBKIT = "AppleWebKit/537.36 (KHTML, like Gecko)"

        @JvmStatic
        fun userAgents(): List<Arguments> =
            listOf(
                Arguments.of(
                    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 Version/18.1 Safari/605.1.15",
                    BrowserName("Safari", "macOS"),
                ),
                Arguments.of(
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0",
                    BrowserName("Firefox", "Windows"),
                ),
                Arguments.of(
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) $WEBKIT Chrome/131.0.0.0 Safari/537.36",
                    BrowserName("Chrome", "Windows"),
                ),
                Arguments.of(
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) $WEBKIT Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0",
                    BrowserName("Edge", "Windows"),
                ),
                Arguments.of(
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) $WEBKIT Chrome/131.0.0.0 Mobile Safari/537.36",
                    BrowserName("Chrome", "Android"),
                ),
                Arguments.of(
                    "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) Version/18.1 Mobile/15E148 Safari/604.1",
                    BrowserName("Safari", "iOS"),
                ),
                Arguments.of(
                    "Mozilla/5.0 (X11; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0",
                    BrowserName("Firefox", "Linux"),
                ),
            )
    }
}
