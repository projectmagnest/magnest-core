package io.projectmagnest.core.auth.domain

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@Tag("CORE-AUTH-4")
class TotpSecretTest {
    @ParameterizedTest
    @CsvSource("f, MY", "fo, MZXQ", "foo, MZXW6", "foob, MZXW6YQ", "fooba, MZXW6YTB", "foobar, MZXW6YTBOI")
    fun `Base32 matches the RFC 4648 test values without padding`(
        plain: String,
        expected: String,
    ) {
        TotpSecret(plain.toByteArray()).base32() shouldBe expected
    }

    @Test
    fun `a new secret has 160 random bits`() {
        val secret = TotpSecret.generate()

        secret.bytes.size shouldBe 20
        secret.base32().length shouldBe 32
        secret.base32() shouldNotBe TotpSecret.generate().base32()
    }

    @Test
    fun `the QR code URI names Magnest and the account`() {
        val secret = TotpSecret("foobar".toByteArray())

        secret.otpauthUri("robin smith") shouldBe
            "otpauth://totp/Magnest%3Arobin%20smith?secret=MZXW6YTBOI&issuer=Magnest&algorithm=SHA1&digits=6&period=30"
        secret.otpauthUri("robin") shouldStartWith "otpauth://totp/Magnest%3Arobin?"
    }

    @Test
    fun `the secret is never printed`() {
        val secret = TotpSecret.generate()

        secret.toString() shouldNotContain secret.base32()
    }
}
