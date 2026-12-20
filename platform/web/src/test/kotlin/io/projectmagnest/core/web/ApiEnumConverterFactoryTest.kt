package io.projectmagnest.core.web

import com.fasterxml.jackson.annotation.JsonValue
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ApiEnumConverterFactoryTest {
    /** Shaped like a generated enum. */
    enum class ListStatus(
        @get:JsonValue val value: String,
    ) {
        CURRENT("current"),
        DELETED("deleted"),
    }

    enum class Plain { ONE, TWO }

    private val factory = ApiEnumConverterFactory()

    @Test
    fun `generated enums are read by their API value, others by name, and unknown values are refused`() {
        factory.getConverter(ListStatus::class.java).convert("deleted") shouldBe ListStatus.DELETED
        shouldThrow<IllegalArgumentException> { factory.getConverter(ListStatus::class.java).convert("DELETED") }
        factory.getConverter(Plain::class.java).convert("TWO") shouldBe Plain.TWO
        shouldThrow<IllegalArgumentException> { factory.getConverter(Plain::class.java).convert("three") }
    }
}
