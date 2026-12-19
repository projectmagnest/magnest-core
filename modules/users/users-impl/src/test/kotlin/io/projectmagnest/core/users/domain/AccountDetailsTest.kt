package io.projectmagnest.core.users.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@Tag("CORE-START-3")
class AccountDetailsTest {
    @Test
    fun `a username is trimmed`() {
        Username.of("  robin ").value shouldBe "robin"
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "   ", "ro@bin", "pa sha", "pa\tsha"])
    fun `a username needs characters and has no @ sign or spaces`(raw: String) {
        shouldThrow<InvalidAccountDetailsException> { Username.of(raw) }.code shouldBe "users.username-invalid"
    }

    @Test
    fun `a username has at most 64 characters`() {
        Username.of("a".repeat(64)).value.length shouldBe 64
        shouldThrow<InvalidAccountDetailsException> { Username.of("a".repeat(65)) }
    }

    @Test
    fun `a display name may contain spaces but not be empty or too long`() {
        DisplayName.of(" Robin K. ").value shouldBe "Robin K."
        shouldThrow<InvalidAccountDetailsException> { DisplayName.of("  ") }.code shouldBe "users.display-name-invalid"
        shouldThrow<InvalidAccountDetailsException> { DisplayName.of("a".repeat(101)) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "  "])
    fun `an empty email address means none`(raw: String) {
        EmailAddress.ofOptional(raw).shouldBeNull()
        EmailAddress.ofOptional(null).shouldBeNull()
    }

    @ParameterizedTest
    @ValueSource(strings = ["robin", "robin@", "@example.com", "pa sha@example.com", "robin@example"])
    fun `an email address needs a basic shape`(raw: String) {
        shouldThrow<InvalidAccountDetailsException> { EmailAddress.ofOptional(raw) }.code shouldBe "users.email-invalid"
    }

    @Test
    fun `a valid email address is trimmed`() {
        EmailAddress.ofOptional(" robin@example.com ")?.value shouldBe "robin@example.com"
    }

    @Test
    fun `any non-empty password is accepted, without rules`() {
        Password.of("a").value shouldBe "a"
        Password.of(" ").value shouldBe " "
    }

    @Test
    fun `an empty or huge password is refused`() {
        shouldThrow<InvalidAccountDetailsException> { Password.of("") }.code shouldBe "users.password-invalid"
        shouldThrow<InvalidAccountDetailsException> { Password.of("a".repeat(1025)) }
    }

    @Test
    fun `a password never shows up in logs`() {
        Password.of("secret").toString() shouldNotContain "secret"
    }
}
