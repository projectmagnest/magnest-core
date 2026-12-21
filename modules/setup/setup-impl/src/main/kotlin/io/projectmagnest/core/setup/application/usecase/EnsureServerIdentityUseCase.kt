package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.setup.application.port.AppAccess
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.application.port.ServerIdentityStore
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair
import io.projectmagnest.core.setup.domain.ServerIdentityMismatchException
import io.projectmagnest.core.setup.domain.ServerIdentityMissingException
import org.slf4j.LoggerFactory

/**
 * On every start: reads the server's identity key pair, or creates it on the first start, and makes sure it belongs
 * to this database, which keeps its public key (EXT-CONN-4). Like the secret key ([EnsureSecretKeyUseCase]):
 *
 * - No installation yet, or one recorded before identities existed: use the key file or create it.
 * - The key file fits the stored public key: use it.
 * - Missing or not fitting while setup is open: nobody can have connected an app yet; create or accept it.
 * - Missing or not fitting after setup: refuse to start ([ServerIdentityMissingException],
 *   [ServerIdentityMismatchException]), unless the admin said the old identity is lost for good ([replaceLost]): then
 *   create or accept it, end every app token (apps no longer recognize the server and must connect again), and warn.
 */
class EnsureServerIdentityUseCase(
    private val store: ServerIdentityStore,
    private val installations: InstallationRepository,
    private val appAccess: AppAccess,
    private val replaceLost: Boolean = false,
    private val newIdentity: () -> ServerIdentityKeyPair = ServerIdentityKeyPair::generate,
) {
    fun execute(): ServerIdentityKeyPair {
        val installation = installations.find()
        val stored = store.load()
        val known = installation?.identityPublicKey
        if (installation == null || known == null) {
            val identity = stored ?: store.create(newIdentity())
            if (installation != null) installations.saveIdentityPublicKey(identity.publicKey())
            return identity
        }
        val fitting = stored?.takeIf { known.contentEquals(it.publicKey()) }
        if (fitting != null && replaceLost) {
            log.warn("The setting MAGNEST_REPLACE_LOST_IDENTITY is on, but the identity fits. Remove the setting.")
        }
        return fitting
            ?: replacement(installation, stored).also { installations.saveIdentityPublicKey(it.publicKey()) }
    }

    /** [stored] is missing or belongs to another database. */
    private fun replacement(
        installation: Installation,
        stored: ServerIdentityKeyPair?,
    ): ServerIdentityKeyPair {
        when {
            installation.isSetupOpen -> {
                // No user yet, so no app has pinned the old identity.
            }

            replaceLost -> {
                val ended = appAccess.revokeAllAppTokens()
                log.warn(
                    "MAGNEST_REPLACE_LOST_IDENTITY is on: {} the identity key {}. {} app and extension connections " +
                        "were ended; every app and extension has to be connected again. Remove the setting again.",
                    if (stored == null) "creating" else "accepting",
                    store.location,
                    ended,
                )
            }

            stored == null -> {
                throw ServerIdentityMissingException(store.location, installation.id)
            }

            else -> {
                throw ServerIdentityMismatchException(store.location, installation.id)
            }
        }
        return stored ?: store.create(newIdentity())
    }

    private companion object {
        val log = LoggerFactory.getLogger(EnsureServerIdentityUseCase::class.java)
    }
}
