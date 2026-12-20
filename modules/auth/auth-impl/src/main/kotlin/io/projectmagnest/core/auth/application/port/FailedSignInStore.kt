package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.common.throttle.FailedAttempts
import java.time.Instant

/** Wrong sign-in attempts per login key and network address, kept across restarts (CORE-AUTH-2). */
interface FailedSignInStore {
    /**
     * The attempts so far, locked until the caller's transaction ends, so parallel guesses are counted one after
     * the other. Needs a running transaction.
     */
    fun lock(
        key: LoginKey,
        address: String,
        now: Instant,
    ): FailedAttempts

    fun save(
        key: LoginKey,
        address: String,
        attempts: FailedAttempts,
        now: Instant,
    )

    fun clear(
        key: LoginKey,
        address: String,
    )

    /** Forgets the counts of [key] from every network address. */
    fun clearAll(key: LoginKey)

    /** Forgets counts whose last wrong attempt was before [before]. Returns how many were removed. */
    fun deleteIdleSince(before: Instant): Int
}
