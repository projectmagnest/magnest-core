package io.projectmagnest.core.setup.application.usecase

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.setup.api.InstallationType
import io.projectmagnest.core.setup.domain.InstallationSettings
import org.junit.jupiter.api.Test

class GetServerInfoUseCaseTest {
    @Test
    fun `returns the server version and installation type`() {
        val useCase = GetServerInfoUseCase(InstallationSettings(InstallationType.PUBLIC)) { "1.2.3" }

        useCase.execute() shouldBe
            ServerInfoResult(serverVersion = "1.2.3", installationType = InstallationType.PUBLIC)
    }
}
