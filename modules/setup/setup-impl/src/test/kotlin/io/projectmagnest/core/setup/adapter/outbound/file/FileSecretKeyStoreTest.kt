package io.projectmagnest.core.setup.adapter.outbound.file

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.setup.application.usecase.EnsureSecretKeyUseCase
import io.projectmagnest.core.setup.application.usecase.InMemoryInstallationRepository
import io.projectmagnest.core.setup.domain.InvalidSecretKeyException
import io.projectmagnest.core.setup.domain.ServerSecretKey
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission

@Tag("CORE-START-1")
class FileSecretKeyStoreTest {
    @TempDir
    lateinit var dataDir: Path

    @Test
    fun `the first start creates the key, later starts keep it`() {
        // when
        val first = EnsureSecretKeyUseCase(FileSecretKeyStore(dataDir), InMemoryInstallationRepository()).execute()
        val second = EnsureSecretKeyUseCase(FileSecretKeyStore(dataDir), InMemoryInstallationRepository()).execute()

        // then
        second shouldBe first
        Files.readString(dataDir.resolve("secret.key")) shouldBe first.encoded()
    }

    @Test
    fun `creates the data folder when it is missing`() {
        val store = FileSecretKeyStore(dataDir.resolve("nested/data"))

        store.load().shouldBeNull()
        EnsureSecretKeyUseCase(store, InMemoryInstallationRepository()).execute()
        Files.exists(dataDir.resolve("nested/data/secret.key")) shouldBe true
    }

    @Test
    fun `only the server's user may read the key`() {
        val store = FileSecretKeyStore(dataDir)
        EnsureSecretKeyUseCase(store, InMemoryInstallationRepository()).execute()

        Files.getPosixFilePermissions(store.file) shouldContainExactlyInAnyOrder
            setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
    }

    @Test
    fun `never overwrites an existing key`() {
        val store = FileSecretKeyStore(dataDir)
        val existing = EnsureSecretKeyUseCase(store, InMemoryInstallationRepository()).execute()

        store.create(ServerSecretKey.generate()) shouldBe existing
        store.load() shouldBe existing
    }

    @Test
    fun `names the key file by its absolute path in messages`() {
        FileSecretKeyStore(dataDir.resolve("a/../data")).location shouldBe dataDir.resolve("data/secret.key").toString()
    }

    @Test
    fun `a damaged key file stops the start instead of being replaced`() {
        Files.writeString(dataDir.resolve("secret.key"), "damaged")

        shouldThrow<InvalidSecretKeyException> {
            EnsureSecretKeyUseCase(FileSecretKeyStore(dataDir), InMemoryInstallationRepository()).execute()
        }
        Files.readString(dataDir.resolve("secret.key")) shouldBe "damaged"
    }
}
