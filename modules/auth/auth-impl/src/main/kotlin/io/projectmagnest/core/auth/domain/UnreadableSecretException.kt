package io.projectmagnest.core.auth.domain

/**
 * A stored secret cannot be decrypted with the current key (`SecretCipher.decrypt`). Internal to auth; use cases turn
 * it into an error with a code, such as [SecondFactorUnreadableException]. Never carries the secret or the key.
 */
class UnreadableSecretException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)
