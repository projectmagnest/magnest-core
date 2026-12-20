package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.auth.domain.PendingSignIn
import io.projectmagnest.core.auth.domain.TokenHash
import java.time.Instant
import java.util.UUID

/** Password steps that wait for their second factor code. */
interface PendingSignInRepository {
    fun insert(pending: PendingSignIn)

    fun findByTokenHash(hash: TokenHash): PendingSignIn?

    fun delete(id: UUID)

    fun deleteByUser(userId: UUID)

    /** Deletes those that expired before [before]. Returns how many. */
    fun deleteExpiredSince(before: Instant): Int
}
