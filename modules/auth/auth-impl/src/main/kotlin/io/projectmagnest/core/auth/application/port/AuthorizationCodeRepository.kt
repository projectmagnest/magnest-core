package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.auth.domain.AuthorizationCode
import io.projectmagnest.core.auth.domain.TokenHash
import java.time.Instant
import java.util.UUID

/** Stores the one-time codes of the app connect flow (CORE-AUTH-7). */
interface AuthorizationCodeRepository {
    fun insert(code: AuthorizationCode)

    /**
     * The code, locked until the caller's transaction ends, so the same code sent twice at the same moment is used
     * only once. Needs a running transaction.
     */
    fun lock(hash: TokenHash): AuthorizationCode?

    fun markUsed(
        hash: TokenHash,
        at: Instant,
        accessTokenId: UUID,
    )

    /** Deletes codes that expired before [before]. Returns how many. */
    fun deleteExpiredSince(before: Instant): Int

    fun deleteByUser(userId: UUID)
}
