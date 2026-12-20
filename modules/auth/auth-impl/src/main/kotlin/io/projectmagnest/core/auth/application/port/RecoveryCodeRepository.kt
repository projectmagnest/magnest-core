package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.auth.domain.TokenHash
import java.time.Instant
import java.util.UUID

/** Hashes of each user's recovery codes. */
interface RecoveryCodeRepository {
    /** The user's codes become exactly [hashes]; the old set stops working. */
    fun replaceAll(
        userId: UUID,
        hashes: List<TokenHash>,
    )

    fun countUnused(userId: UUID): Int

    /** Marks the unused code [hash] of [userId] as used at [at]. Returns false if there is no such unused code. */
    fun use(
        userId: UUID,
        hash: TokenHash,
        at: Instant,
    ): Boolean

    fun deleteAll(userId: UUID)
}
