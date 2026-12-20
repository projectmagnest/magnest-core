package io.projectmagnest.core.setup.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@Tag("CORE-START-1")
class ServerSecretKeyTest {
    @Test
    fun `a new key has 256 random bits and survives being written and read`() {
        val key = ServerSecretKey.generate()

        key.bytes().size shouldBe 32
        ServerSecretKey.decode(key.encoded()) shouldBe key
        key shouldNotBe ServerSecretKey.generate()
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "not base64!", "c2hvcnQ="])
    fun `a damaged key file is refused`(text: String) {
        shouldThrow<InvalidSecretKeyException> { ServerSecretKey.decode(text) }
    }

    @Test
    fun `the key is never printed`() {
        val key = ServerSecretKey.generate()

        key.toString() shouldNotContain key.encoded()
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `derived keys are stable per purpose and unrelated between purposes`() {
        val key = ServerSecretKey.generate()
        val sameKey = ServerSecretKey.decode(key.encoded())

        key.derive("totp-secret").size shouldBe 32
        key.derive("totp-secret") shouldBe sameKey.derive("totp-secret")
        key.derive("totp-secret") shouldNotBe key.derive("other")
        key.derive("totp-secret") shouldNotBe key.bytes()
        key.derive("totp-secret") shouldNotBe ServerSecretKey.generate().derive("totp-secret")
    }

    @Test
    fun `the check recognises the same key, differs for another, and is neither the key nor a key in use`() {
        val key = ServerSecretKey.generate()

        key.check() shouldBe ServerSecretKey.decode(key.encoded()).check()
        key.check() shouldNotBe ServerSecretKey.generate().check()
        key.check().bytes() shouldNotBe key.bytes()
        key.check().bytes() shouldNotBe key.derive("auth.totp-secret")
        key.check().toString() shouldNotContain "="
    }
}
