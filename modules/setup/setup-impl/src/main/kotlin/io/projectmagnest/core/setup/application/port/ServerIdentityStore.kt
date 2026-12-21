package io.projectmagnest.core.setup.application.port

import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair

/** Where the server's identity key pair lives: a file in the data folder, never the database. */
interface ServerIdentityStore {
    /** Where the key pair is kept, for messages to the admin. */
    val location: String

    /** The stored key pair, or `null` if none exists yet. Throws `InvalidServerIdentityException` if it is damaged. */
    fun load(): ServerIdentityKeyPair?

    /** Stores a new key pair. Never overwrites an existing one; returns the key pair stored afterwards. */
    fun create(identity: ServerIdentityKeyPair): ServerIdentityKeyPair
}
