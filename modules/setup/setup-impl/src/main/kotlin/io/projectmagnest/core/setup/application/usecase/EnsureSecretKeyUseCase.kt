package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.setup.application.port.SecretKeyStore
import io.projectmagnest.core.setup.domain.ServerSecretKey

/** On every start: uses the stored secret key, or creates it on the first start (CORE-START-1). */
class EnsureSecretKeyUseCase(
    private val store: SecretKeyStore,
    private val newKey: () -> ServerSecretKey = ServerSecretKey::generate,
) {
    fun execute(): ServerSecretKey = store.load() ?: store.create(newKey())
}
