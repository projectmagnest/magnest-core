package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.application.port.SecretKeyStore
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.SecretKeyMismatchException
import io.projectmagnest.core.setup.domain.SecretKeyMissingException
import io.projectmagnest.core.setup.domain.ServerSecretKey
import org.slf4j.LoggerFactory

/**
 * On every start: reads the server's secret key, or creates it on the first start, and makes sure it belongs to this
 * database (CORE-START-1). The database keeps the key's [io.projectmagnest.core.setup.domain.SecretKeyCheck]:
 *
 * - No installation yet: the first start. Use the key file or create it; [RecordFirstStartUseCase] stores its check.
 * - The key file fits the stored check (or there is none yet, from before checks existed): use it, store its check.
 * - Missing or not fitting while setup is open: no user exists, so nothing can be encrypted yet; create or accept it.
 * - Missing or not fitting after setup: refuse to start ([SecretKeyMissingException], [SecretKeyMismatchException]),
 *   unless the admin said the old key is lost for good ([replaceLostKey]): then create or accept it, with a warning.
 */
class EnsureSecretKeyUseCase(
    private val store: SecretKeyStore,
    private val installations: InstallationRepository,
    private val replaceLostKey: Boolean = false,
    private val newKey: () -> ServerSecretKey = ServerSecretKey::generate,
) {
    fun execute(): ServerSecretKey {
        val installation = installations.find()
        val stored = store.load()
        if (installation == null) return stored ?: store.create(newKey())
        val fits = stored != null && installation.secretKeyCheck.let { it == null || it == stored.check() }
        val key = if (fits) checkNotNull(stored) else replacement(installation, stored)
        if (fits && replaceLostKey) {
            log.warn("The setting MAGNEST_REPLACE_LOST_SECRET_KEY is on, but the secret key fits. Remove the setting.")
        }
        if (installation.secretKeyCheck != key.check()) installations.saveSecretKeyCheck(key.check())
        return key
    }

    /** [stored] is missing or belongs to another database. */
    private fun replacement(
        installation: Installation,
        stored: ServerSecretKey?,
    ): ServerSecretKey {
        when {
            installation.isSetupOpen -> {
                // No user yet, so nothing is encrypted with the old key.
            }

            replaceLostKey -> {
                log.warn(
                    "MAGNEST_REPLACE_LOST_SECRET_KEY is on: {} the secret key {}. Values encrypted with the old key, " +
                        "such as authenticator app secrets, cannot be read any more: those users sign in with a " +
                        "recovery code, or an admin turns off their second factor. Remove the setting again.",
                    if (stored == null) "creating" else "accepting",
                    store.location,
                )
            }

            stored == null -> {
                throw SecretKeyMissingException(store.location, installation.id)
            }

            else -> {
                throw SecretKeyMismatchException(store.location, installation.id)
            }
        }
        return stored ?: store.create(newKey())
    }

    private companion object {
        val log = LoggerFactory.getLogger(EnsureSecretKeyUseCase::class.java)
    }
}
