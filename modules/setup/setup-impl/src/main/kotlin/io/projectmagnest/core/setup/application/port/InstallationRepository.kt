package io.projectmagnest.core.setup.application.port

import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.SecretKeyCheck
import java.time.Instant

/** Stores the single [Installation] row. */
interface InstallationRepository {
    fun find(): Installation?

    /** Saves [installation] unless one exists already. Returns the stored one; safe when called concurrently. */
    fun saveIfAbsent(installation: Installation): Installation

    /**
     * Reads the installation and locks its row until the current transaction ends, so that two setup requests
     * run one after the other (CORE-START-5). Must be called inside a transaction.
     */
    fun lockForSetup(): Installation?

    fun markSetupCompleted(at: Instant)

    /** Remembers which secret key belongs to this installation (CORE-START-1). */
    fun saveSecretKeyCheck(check: SecretKeyCheck)

    /** Remembers which identity belongs to this installation (EXT-CONN-4). */
    fun saveIdentityPublicKey(publicKey: ByteArray)
}
