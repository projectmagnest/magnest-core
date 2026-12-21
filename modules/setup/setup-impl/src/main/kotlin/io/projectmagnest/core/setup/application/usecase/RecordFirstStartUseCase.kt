package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.SecretKeyCheck
import java.time.Clock
import java.util.UUID

/**
 * Records the installation on the very first start, with the [secretKeyCheck] of the key created just before
 * (CORE-START-1) and the public key of the identity created just before (EXT-CONN-4). Later starts return the
 * existing record.
 */
class RecordFirstStartUseCase(
    private val repository: InstallationRepository,
    private val clock: Clock,
    private val secretKeyCheck: SecretKeyCheck,
    private val identityPublicKey: ByteArray? = null,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    fun execute(): Installation =
        repository.find()
            ?: repository.saveIfAbsent(
                Installation(
                    newId(),
                    clock.instant(),
                    secretKeyCheck = secretKeyCheck,
                    identityPublicKey = identityPublicKey,
                ),
            )
}
