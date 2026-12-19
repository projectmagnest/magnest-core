package io.projectmagnest.core.auth.domain

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource

class SessionTokenTest {
    @Test
    fun `tokens are random, url safe and parse back`() {
        val first = SessionToken.generate()
        val second = SessionToken.generate()

        first.value shouldNotBe second.value
        first.value.length shouldBe 43
        SessionToken.parse(first.value)!!.hash() shouldBe first.hash()
    }

    @Test
    fun `the hash is stable and differs per token`() {
        val token = SessionToken.generate()

        token.hash() shouldBe token.hash()
        token.hash() shouldNotBe SessionToken.generate().hash()
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["", "short", "this-is-not-a-token-because-it-has-a-space !!"])
    fun `anything else is not a token`(raw: String?) {
        SessionToken.parse(raw).shouldBeNull()
    }

    @Test
    fun `tokens are never printed`() {
        val token = SessionToken.generate()

        token.toString() shouldNotContain token.value
    }
}
