package io.projectmagnest.core.setup.application.port

import io.projectmagnest.core.setup.domain.ServerSecretKey

/** Where the server's secret key lives: a file in the data folder, never the database. */
interface SecretKeyStore {
    /** Where the key is kept, for messages to the admin, e.g. the file's absolute path. */
    val location: String

    /** The stored key, or `null` if none exists yet. Throws `InvalidSecretKeyException` if it cannot be read. */
    fun load(): ServerSecretKey?

    /** Stores a new key. Never overwrites an existing one; returns the key that is stored afterwards. */
    fun create(key: ServerSecretKey): ServerSecretKey
}
