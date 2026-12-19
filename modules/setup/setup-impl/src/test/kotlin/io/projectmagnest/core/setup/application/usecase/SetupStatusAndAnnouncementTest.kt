package io.projectmagnest.core.setup.application.usecase

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.setup.api.InstallationType
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.InstallationSettings
import io.projectmagnest.core.setup.domain.SetupCode
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class SetupStatusAndAnnouncementTest {
    private val now = Instant.parse("2026-12-19T10:00:00Z")
    private val open = Installation(UUID.randomUUID(), now)
    private val completed = open.copy(setupCompletedAt = now)
    private val code = SetupCode.of("7K2D-9QXM-4HB1")

    private fun status(
        type: InstallationType,
        installation: Installation,
        secure: Boolean,
    ) = GetSetupStatusUseCase(InstallationRepositoryWith(installation), InstallationSettings(type))
        .execute(GetSetupStatusQuery(secure))

    private fun announcement(
        type: InstallationType,
        installation: Installation,
    ) = AnnounceSetupUseCase(InstallationRepositoryWith(installation), InstallationSettings(type)) { code }.execute()

    @Test
    @Tag("CORE-START-3")
    fun `setup is open on a home server until the admin exists, without a code`() {
        status(InstallationType.HOME, open, secure = false) shouldBe
            SetupStatusResult(open = true, setupCodeRequired = false, httpsRequired = false, secureConnection = false)
        status(InstallationType.HOME, completed, secure = false).open shouldBe false
    }

    @Test
    @Tag("CORE-START-4")
    fun `a public server asks for the code while setup is open`() {
        status(InstallationType.PUBLIC, open, secure = true).setupCodeRequired shouldBe true
        status(InstallationType.PUBLIC, completed, secure = true).setupCodeRequired shouldBe false
    }

    @Test
    @Tag("CORE-START-6")
    fun `a public server over plain HTTP is told that HTTPS is required`() {
        status(InstallationType.PUBLIC, open, secure = false).httpsRequired shouldBe true
        status(InstallationType.PUBLIC, completed, secure = false).httpsRequired shouldBe true
        status(InstallationType.PUBLIC, open, secure = true).httpsRequired shouldBe false
    }

    @Test
    @Tag("CORE-START-4")
    fun `the log shows the code only on a public server while setup is open`() {
        announcement(InstallationType.PUBLIC, open) shouldBe SetupAnnouncementResult.OpenWithCode("7K2D-9QXM-4HB1")
        announcement(InstallationType.HOME, open) shouldBe SetupAnnouncementResult.Open
        announcement(InstallationType.PUBLIC, completed) shouldBe SetupAnnouncementResult.Completed
    }

    private class InstallationRepositoryWith(
        installation: Installation,
    ) : io.projectmagnest.core.setup.application.port.InstallationRepository by InMemoryInstallationRepository(
            installation,
        )
}
