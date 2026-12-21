package io.projectmagnest.core.setup.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair
import io.projectmagnest.core.setup.domain.ServerIdentityMismatchException
import io.projectmagnest.core.setup.domain.ServerIdentityMissingException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@Tag("EXT-CONN-4")
class EnsureServerIdentityUseCaseTest {
    private val store = InMemoryServerIdentityStore()
    private val installations = InMemoryInstallationRepository()
    private var revoked = 0

    private fun ensure(replaceLost: Boolean = false) =
        EnsureServerIdentityUseCase(store, installations, { 3.also { revoked += it } }, replaceLost).execute()

    private fun installation(
        publicKey: ByteArray?,
        setupDone: Boolean = true,
    ) = Installation(
        UUID.randomUUID(),
        Instant.EPOCH,
        setupCompletedAt = if (setupDone) Instant.EPOCH else null,
        identityPublicKey = publicKey,
    )

    @Test
    fun `the first start creates an identity, later starts keep it`() {
        // when
        val first = ensure()
        installations.stored = installation(first.publicKey())
        val second = ensure()

        // then
        second.publicKey().contentEquals(first.publicKey()) shouldBe true
    }

    @Test
    fun `a fresh install gets another identity`() {
        val one = ensure()
        val other = EnsureServerIdentityUseCase(InMemoryServerIdentityStore(), InMemoryInstallationRepository(), { 0 })
        other.execute().publicKey().contentEquals(one.publicKey()) shouldBe false
    }

    @Test
    fun `an installation from before identities existed gets one and remembers it`() {
        // given
        installations.stored = installation(publicKey = null)

        // when
        val identity = ensure()

        // then
        installations.stored?.identityPublicKey?.contentEquals(identity.publicKey()) shouldBe true
    }

    @Test
    fun `a missing or foreign key file after setup stops the start`() {
        installations.stored = installation(ServerIdentityKeyPair.generate().publicKey())
        shouldThrow<ServerIdentityMissingException> { ensure() }

        store.identity = ServerIdentityKeyPair.generate()
        shouldThrow<ServerIdentityMismatchException> { ensure() }
        revoked shouldBe 0
    }

    @Test
    fun `while setup is open a missing key is simply created`() {
        installations.stored = installation(ServerIdentityKeyPair.generate().publicKey(), setupDone = false)
        val identity = ensure()
        installations.stored?.identityPublicKey?.contentEquals(identity.publicKey()) shouldBe true
    }

    @Test
    fun `an identity lost for good is replaced on request, and every app token ends`() {
        // given
        val old = ServerIdentityKeyPair.generate().publicKey()
        installations.stored = installation(old)

        // when
        val identity = ensure(replaceLost = true)

        // then
        identity.publicKey() shouldNotBe old
        installations.stored?.identityPublicKey?.contentEquals(identity.publicKey()) shouldBe true
        revoked shouldBe 3
        ensure(replaceLost = true)
        revoked shouldBe 3
    }
}
