package io.projectmagnest.core.setup.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.setup.api.InstallationType
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource

@Tag("CORE-START-2")
class InstallationSettingsTest {
    @Test
    fun `reads home`() {
        InstallationSettings.fromSetting("home").installationType shouldBe InstallationType.HOME
    }

    @Test
    fun `reads public regardless of case and spaces`() {
        InstallationSettings.fromSetting(" Public ").installationType shouldBe InstallationType.PUBLIC
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["", "  ", "cloud", "homeserver"])
    fun `refuses a missing or unknown value`(raw: String?) {
        shouldThrow<InvalidInstallationTypeException> { InstallationSettings.fromSetting(raw) }
    }

    @Test
    fun `names the wrong value in the message`() {
        shouldThrow<InvalidInstallationTypeException> { InstallationSettings.fromSetting("cloud") }
            .message shouldContain "'cloud'"
    }
}
