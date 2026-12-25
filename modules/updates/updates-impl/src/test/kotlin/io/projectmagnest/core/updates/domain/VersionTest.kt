package io.projectmagnest.core.updates.domain

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@Tag("CORE-UPD-1")
class VersionTest {
    private fun v(text: String) = checkNotNull(Version.parseOrNull(text))

    @Test
    fun `an alpha comes before the version it names`() {
        listOf("0.1.0-alpha.1", "0.1.0-alpha.2", "0.1.0-alpha.10", "0.1.0", "0.1.1-alpha.1", "0.1.1", "0.2.0", "1.0.0")
            .map(::v)
            .zipWithNext()
            .forEach { (older, newer) -> (older < newer) shouldBe true }
    }

    @ParameterizedTest
    @ValueSource(strings = ["dev", "v0.1.0", "0.1", "0.1.0-beta.1", "0.1.0-alpha.0", "01.1.0", "0.1.0-alpha.1 ", ""])
    fun `anything but a release version is not a version`(text: String) {
        Version.parseOrNull(text) shouldBe null
    }

    @Test
    fun `prints as it was written`() {
        v("0.1.0-alpha.3").toString() shouldBe "0.1.0-alpha.3"
        v("2.10.0").isAlpha shouldBe false
    }
}
