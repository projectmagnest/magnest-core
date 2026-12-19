package io.projectmagnest.core.setup.domain

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource

@Tag("CORE-START-4")
class SetupCodeTest {
    private val code = SetupCode.of("7K2D-9QXM-4HB1")

    @Test
    fun `a new code has 12 characters in groups of four`() {
        SetupCode.generate().display shouldMatch
            Regex("^[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}$")
    }

    @Test
    fun `every code is different`() {
        SetupCode.generate().display shouldNotBe SetupCode.generate().display
    }

    @ParameterizedTest
    @ValueSource(strings = ["7K2D-9QXM-4HB1", "7k2d9qxm4hb1", " 7K2D 9QXM 4HB1 ", "7K2D-9QXM-4HBI", "7K2D-9QXM-4HBl"])
    fun `case, dashes, spaces and look-alike letters do not matter`(input: String) {
        code.matches(input) shouldBe true
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["", "7K2D-9QXM-4HB2", "7K2D-9QXM-4HB", "7K2D-9QXM-4HB11"])
    fun `anything else is wrong`(input: String?) {
        code.matches(input) shouldBe false
    }

    @Test
    fun `the code is not printed by accident`() {
        code.toString() shouldNotContain "7K2D"
    }
}
