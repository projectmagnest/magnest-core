package io.projectmagnest.core.users.api

import java.time.Instant

/**
 * How a user signs in, as far as admins may see and change it (CORE-USER-8). Implemented by the auth context, which
 * owns second factors; the users context only asks.
 */
interface AccountAccess {
    /** When each of [users] turned on the second factor; users without one are left out. */
    fun secondFactorSince(users: Collection<UserId>): Map<UserId, Instant>

    /**
     * Removes the user's second factor and recovery codes and adds the [AccountNoticeKind.SECOND_FACTOR_OFF] notice,
     * in the caller's transaction. The password does not change. Returns whether it was on.
     */
    fun turnOffSecondFactor(id: UserId): Boolean
}
