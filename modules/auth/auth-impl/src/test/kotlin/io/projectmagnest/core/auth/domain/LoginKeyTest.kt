package io.projectmagnest.core.auth.domain

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.UUID

@Tag("CORE-AUTH-2")
class LoginKeyTest {
    @Test
    fun `an account is counted by its id`() {
        val id = UUID.fromString("00000000-0000-0000-0000-000000000001")

        LoginKey.forAccount(id).value shouldBe "user:00000000-0000-0000-0000-000000000001"
    }

    @Test
    fun `an unknown login is kept only as a hash, ignoring case and spaces`() {
        val key = LoginKey.forUnknownLogin(" Nobody@Example.com ")

        key.value shouldStartWith "login:"
        key.value shouldNotContain "nobody"
        key shouldBe LoginKey.forUnknownLogin("nobody@example.com")
    }
}
