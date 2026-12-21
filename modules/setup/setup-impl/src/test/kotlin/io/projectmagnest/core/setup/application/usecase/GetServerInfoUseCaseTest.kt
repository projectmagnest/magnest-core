package io.projectmagnest.core.setup.application.usecase

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.setup.api.InstallationType
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.InstallationSettings
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class GetServerInfoUseCaseTest {
    private val identity = ServerIdentityKeyPair.generate()
    private val installations = InMemoryInstallationRepository()

    private fun useCase(type: InstallationType) =
        GetServerInfoUseCase(InstallationSettings(type), { "1.2.3" }, installations, identity)

    @Test
    fun `returns the server version, installation type and identity`() {
        val info = useCase(InstallationType.HOME).execute(secureConnection = false)

        info.serverVersion shouldBe "1.2.3"
        info.installationType shouldBe InstallationType.HOME
        info.identityPublicKey.contentEquals(identity.publicKey()) shouldBe true
        info.httpsRequired shouldBe false
    }

    @Test
    @Tag("CORE-AUTH-7")
    fun `says whether setup is open and whether a public server refuses plain HTTP`() {
        useCase(InstallationType.PUBLIC).execute(secureConnection = false).run {
            setupOpen shouldBe true
            httpsRequired shouldBe true
        }
        installations.stored = Installation(UUID.randomUUID(), Instant.EPOCH, setupCompletedAt = Instant.EPOCH)
        useCase(InstallationType.PUBLIC).execute(secureConnection = true).run {
            setupOpen shouldBe false
            httpsRequired shouldBe false
        }
    }
}
