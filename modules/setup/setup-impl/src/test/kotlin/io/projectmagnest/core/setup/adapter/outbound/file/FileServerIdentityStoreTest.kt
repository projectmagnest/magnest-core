package io.projectmagnest.core.setup.adapter.outbound.file

import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.setup.application.usecase.EnsureServerIdentityUseCase
import io.projectmagnest.core.setup.application.usecase.InMemoryInstallationRepository
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission

@Tag("EXT-CONN-4")
class FileServerIdentityStoreTest {
    @TempDir
    lateinit var dataDir: Path

    @Test
    fun `the identity is kept in the data folder, readable only by the server's user, and never replaced`() {
        // when
        val first =
            EnsureServerIdentityUseCase(FileServerIdentityStore(dataDir), InMemoryInstallationRepository(), { 0 })
                .execute()
        val second = FileServerIdentityStore(dataDir).create(ServerIdentityKeyPair.generate())

        // then
        second.publicKey().contentEquals(first.publicKey()) shouldBe true
        val file = dataDir.resolve("identity.key")
        FileServerIdentityStore(dataDir).load()?.publicKey()?.contentEquals(first.publicKey()) shouldBe true
        if (file.fileSystem.supportedFileAttributeViews().contains("posix")) {
            Files.getPosixFilePermissions(file) shouldContainExactlyInAnyOrder
                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
        }
    }
}
