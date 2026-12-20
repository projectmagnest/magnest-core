package io.projectmagnest.core.setup.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.SecretKeyMismatchException
import io.projectmagnest.core.setup.domain.SecretKeyMissingException
import io.projectmagnest.core.setup.domain.ServerSecretKey
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@Tag("CORE-START-1")
class EnsureSecretKeyUseCaseTest {
    private val oldKey = ServerSecretKey.generate()
    private val newKey = ServerSecretKey.generate()
    private val installationId = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val firstStart = Instant.parse("2026-12-19T22:35:00Z")
    private val store = InMemorySecretKeyStore()
    private val installations = InMemoryInstallationRepository()

    @Test
    fun `the first start creates the key, and recording the installation stores its check`() {
        // when
        val key = ensure()

        // then
        key shouldBe newKey
        store.key shouldBe newKey
        installations.stored.shouldBeNull()
    }

    @Test
    fun `before the installation is recorded, an existing key file is used`() {
        store.key = oldKey

        ensure() shouldBe oldKey
    }

    @Test
    fun `a later start uses the key that fits the stored check`() {
        // given
        store.key = oldKey
        installations.stored = installation(setupDone = true, check = true)

        // then
        ensure() shouldBe oldKey
        installations.stored?.secretKeyCheck shouldBe oldKey.check()
    }

    @Test
    fun `an installation from before the check existed keeps its key and gets the check`() {
        // given
        store.key = oldKey
        installations.stored = installation(setupDone = true, check = false)

        // then
        ensure() shouldBe oldKey
        installations.stored?.secretKeyCheck shouldBe oldKey.check()
    }

    @Test
    fun `a missing key file after setup stops the start and creates nothing`() {
        // given
        installations.stored = installation(setupDone = true, check = true)

        // when
        val failure = shouldThrow<SecretKeyMissingException> { ensure() }

        // then
        failure.message shouldContain "/data/secret.key is missing"
        failure.message shouldContain installationId.toString()
        store.key.shouldBeNull()
        installations.stored?.secretKeyCheck shouldBe oldKey.check()
    }

    @Test
    fun `a missing key file stops the start even for an installation from before the check existed`() {
        installations.stored = installation(setupDone = true, check = false)

        shouldThrow<SecretKeyMissingException> { ensure() }
        store.key.shouldBeNull()
    }

    @Test
    fun `a key file from another server stops the start and is left alone`() {
        // given
        store.key = newKey
        installations.stored = installation(setupDone = true, check = true)

        // when
        shouldThrow<SecretKeyMismatchException> { ensure() }

        // then
        store.key shouldBe newKey
        installations.stored?.secretKeyCheck shouldBe oldKey.check()
    }

    @Test
    fun `while setup is open nothing is encrypted yet, so a missing key is simply created again`() {
        // given
        installations.stored = installation(setupDone = false, check = true)

        // then
        ensure() shouldBe newKey
        installations.stored?.secretKeyCheck shouldBe newKey.check()
    }

    @Test
    fun `while setup is open a key file from elsewhere is accepted`() {
        store.key = newKey
        installations.stored = installation(setupDone = false, check = true)

        ensure() shouldBe newKey
        installations.stored?.secretKeyCheck shouldBe newKey.check()
    }

    @Test
    fun `with the setting for a key lost for good, a new key is created and becomes the installation's key`() {
        // given
        installations.stored = installation(setupDone = true, check = true)

        // when
        val key = ensure(replaceLostKey = true)

        // then
        key shouldBe newKey
        store.key shouldBe newKey
        installations.stored?.secretKeyCheck shouldBe newKey.check()
        ensure() shouldBe newKey
    }

    @Test
    fun `with the setting for a key lost for good, the key file that is there is accepted`() {
        store.key = newKey
        installations.stored = installation(setupDone = true, check = true)

        ensure(replaceLostKey = true) shouldBe newKey
        installations.stored?.secretKeyCheck shouldBe newKey.check()
    }

    @Test
    fun `the setting changes nothing when the key fits`() {
        store.key = oldKey
        installations.stored = installation(setupDone = true, check = true)

        ensure(replaceLostKey = true) shouldBe oldKey
        installations.stored?.secretKeyCheck shouldBe oldKey.check()
        oldKey.check() shouldNotBe newKey.check()
    }

    private fun ensure(replaceLostKey: Boolean = false) =
        EnsureSecretKeyUseCase(store, installations, replaceLostKey) { newKey }.execute()

    private fun installation(
        setupDone: Boolean,
        check: Boolean,
    ) = Installation(
        installationId,
        firstStart,
        setupCompletedAt = if (setupDone) firstStart.plusSeconds(60) else null,
        secretKeyCheck = if (check) oldKey.check() else null,
    )
}
