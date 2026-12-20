package io.projectmagnest.core.auth.domain

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@Tag("CORE-AUTH-6")
class RecoveryCodeTest {
    @Test
    fun `a set has 10 different codes shown like hvue-n8ws`() {
        val codes = RecoveryCode.generateSet()

        codes shouldHaveSize 10
        codes.map { it.display }.toSet() shouldHaveSize 10
        codes.forEach { it.display shouldMatch Regex("[a-z2-9]{4}-[a-z2-9]{4}") }
    }

    @ParameterizedTest
    @ValueSource(strings = ["hvue-n8ws", "HVUE-N8WS", "hvuen8ws", " hvue n8ws "])
    fun `case, spaces and the dash do not matter`(typed: String) {
        RecoveryCode.parse(typed)?.hash() shouldBe RecoveryCode.parse("hvue-n8ws")?.hash()
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "hvue-n8w", "hvue-n8wsx", "hvue-n8w0", "hvue-n8wl", "123456"])
    fun `what cannot be a recovery code is refused before any lookup`(typed: String) {
        RecoveryCode.parse(typed) shouldBe null
    }

    @Test
    fun `a code is never printed`() {
        val code = RecoveryCode.generate()

        code.toString() shouldNotContain code.display
    }
}
