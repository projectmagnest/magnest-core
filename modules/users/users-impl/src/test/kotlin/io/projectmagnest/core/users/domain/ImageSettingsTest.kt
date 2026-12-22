package io.projectmagnest.core.users.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@Tag("CORE-IMG-14")
class ImageSettingsTest {
    @Test
    fun `the default is 1024 px and 95 percent`() {
        ImageSettings.DEFAULT shouldBe ImageSettings.of(1024, 95)
    }

    @ParameterizedTest
    @CsvSource("1024,90", "1080,95", "1280,100")
    fun `the offered sides and qualities are accepted`(
        side: Int,
        quality: Int,
    ) {
        ImageSettings.of(side, quality).maxSide shouldBe side
    }

    @ParameterizedTest
    @CsvSource("2560,95", "1000,95", "1024,80", "1024,0", "0,95")
    fun `anything else is refused, larger sizes included`(
        side: Int,
        quality: Int,
    ) {
        shouldThrow<ImageSettingsInvalidException> { ImageSettings.of(side, quality) }.code shouldBe
            "users.image-settings-invalid"
    }
}
