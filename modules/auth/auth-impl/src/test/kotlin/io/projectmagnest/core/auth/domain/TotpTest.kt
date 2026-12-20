package io.projectmagnest.core.auth.domain

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.Instant

@Tag("CORE-AUTH-4")
class TotpTest {
    // RFC 6238 appendix B, SHA-1: the key is "12345678901234567890". The RFC lists 8 digits; apps use the last 6.
    private val rfcSecret = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    @ParameterizedTest
    @CsvSource(
        "59, 287082",
        "1111111109, 081804",
        "1111111111, 050471",
        "1234567890, 005924",
        "2000000000, 279037",
        "20000000000, 353130",
    )
    fun `codes match the RFC 6238 test values`(
        epochSecond: Long,
        expected: String,
    ) {
        Totp.code(rfcSecret, Totp.stepAt(Instant.ofEpochSecond(epochSecond))) shouldBe expected
    }

    @Test
    fun `the code before and after the current one are accepted, older and newer ones are not`() {
        val now = Instant.ofEpochSecond(1_234_567_890)
        val step = Totp.stepAt(now)

        Totp.matchingStep(rfcSecret, Totp.code(rfcSecret, step - 1), now, null) shouldBe step - 1
        Totp.matchingStep(rfcSecret, Totp.code(rfcSecret, step + 1), now, null) shouldBe step + 1
        Totp.matchingStep(rfcSecret, Totp.code(rfcSecret, step - 2), now, null) shouldBe null
        Totp.matchingStep(rfcSecret, Totp.code(rfcSecret, step + 2), now, null) shouldBe null
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `a code that was used, or an older one, does not work again`() {
        val now = Instant.ofEpochSecond(1_234_567_890)
        val step = Totp.stepAt(now)

        Totp.matchingStep(rfcSecret, Totp.code(rfcSecret, step), now, lastUsedStep = step) shouldBe null
        Totp.matchingStep(rfcSecret, Totp.code(rfcSecret, step - 1), now, lastUsedStep = step) shouldBe null
        Totp.matchingStep(rfcSecret, Totp.code(rfcSecret, step + 1), now, lastUsedStep = step) shouldBe step + 1
    }

    @ParameterizedTest
    @CsvSource("''", "12345", "1234567", "abcdef", "12 34 5x")
    fun `anything that is not 6 digits is wrong`(typed: String) {
        Totp.matchingStep(rfcSecret, typed, Instant.ofEpochSecond(59), null) shouldBe null
    }

    @Test
    fun `spaces in a typed code are ignored`() {
        Totp.matchingStep(rfcSecret, "287 082", Instant.ofEpochSecond(59), null) shouldBe 1L
    }
}
