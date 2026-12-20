package io.projectmagnest.core.common.crypto

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("CORE-AUTH-4")
class HmacTest {
    @Test
    fun `HMAC-SHA1 matches the RFC 2202 test value`() {
        // RFC 2202, test case 2.
        Hmac.sha1("Jefe".toByteArray(), "what do ya want for nothing?".toByteArray()).toHexString() shouldBe
            "effcdf6ae5eb2fa2d27416d5f184df9c259a7c79"
    }
}
