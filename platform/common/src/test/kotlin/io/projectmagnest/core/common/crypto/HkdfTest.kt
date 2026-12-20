package io.projectmagnest.core.common.crypto

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("CORE-AUTH-4")
class HkdfTest {
    @Test
    fun `HKDF-SHA256 matches the RFC 5869 test value`() {
        // RFC 5869, test case 1.
        val key =
            Hkdf.sha256(
                inputKey = "0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b".hexToByteArray(),
                salt = "000102030405060708090a0b0c".hexToByteArray(),
                info = "f0f1f2f3f4f5f6f7f8f9".hexToByteArray(),
                length = 42,
            )

        key.toHexString() shouldBe
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"
    }
}
