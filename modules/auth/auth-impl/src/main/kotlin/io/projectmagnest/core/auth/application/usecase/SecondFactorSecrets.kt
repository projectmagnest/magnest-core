package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.SecretCipher
import io.projectmagnest.core.auth.domain.SecondFactorUnreadableException
import io.projectmagnest.core.auth.domain.UnreadableSecretException
import org.slf4j.LoggerFactory
import java.util.UUID

private val log = LoggerFactory.getLogger("io.projectmagnest.core.auth.application.usecase.SecondFactorSecrets")

/**
 * Decrypts a user's authenticator app secret. One that cannot be read becomes [SecondFactorUnreadableException]
 * (`auth.second-factor-unreadable`, HTTP 500) and an ERROR in the log, because an admin has to act.
 */
internal fun SecretCipher.decryptSecondFactor(
    userId: UUID,
    encrypted: ByteArray,
): ByteArray =
    try {
        decrypt(encrypted)
    } catch (e: UnreadableSecretException) {
        log.error(
            "The authenticator app secret of user {} cannot be read: the server's secret key is not the one it was " +
                "stored with. Restore the matching secret key file, or let the user sign in with a recovery code " +
                "and turn the second factor off and on again. See the setup docs on the secret key.",
            userId,
        )
        throw SecondFactorUnreadableException(e)
    }
