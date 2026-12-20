package io.projectmagnest.core.users.domain

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("CORE-AUTH-10")
class LinkTokenTest {
    @Test
    fun `a token is 256 random bits in URL-safe Base64`() {
        val token = LinkToken.generate()

        token.value shouldMatch Regex("[A-Za-z0-9_-]{43}")
        LinkToken.generate() shouldNotBe token
    }

    @Test
    fun `only its hash and start are kept, and it is not printed`() {
        val token = LinkToken.generate()

        token.hash().size shouldBe 32
        token.start() shouldBe token.value.take(6)
        token.toString() shouldNotContain token.value
    }

    @Test
    fun `text in another form is no token`() {
        LinkToken.parse(null).shouldBeNull()
        LinkToken.parse("short").shouldBeNull()
        LinkToken.parse("a".repeat(42) + "=").shouldBeNull()
        LinkToken.parse(" " + "a".repeat(43) + " ")?.value shouldBe "a".repeat(43)
    }
}
