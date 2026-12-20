package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.auth.domain.SecondFactor
import java.time.Instant
import java.util.UUID

/** Stores each user's authenticator app (at most one per user). */
interface SecondFactorRepository {
    fun find(userId: UUID): SecondFactor?

    /** Like [find], and locks the row until the transaction ends, so a code cannot be used twice at the same moment. */
    fun lock(userId: UUID): SecondFactor?

    /** Inserts or replaces the user's row. */
    fun save(secondFactor: SecondFactor)

    fun delete(userId: UUID)

    /** When each of [userIds] turned the second factor on; users without a working one are left out. */
    fun enabledSince(userIds: Collection<UUID>): Map<UUID, Instant>
}
