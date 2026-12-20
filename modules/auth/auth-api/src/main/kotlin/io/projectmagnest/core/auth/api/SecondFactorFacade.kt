package io.projectmagnest.core.auth.api

import io.projectmagnest.core.users.api.UserId

/** What others may do with a user's second factor without the user. */
interface SecondFactorFacade {
    /**
     * Turns the user's second factor off for them, as an admin does for someone who lost their phone (CORE-AUTH-12,
     * later CORE-USER-8): the secret and the recovery codes are deleted, and the user is told after the next
     * sign-in. Returns whether it was on.
     */
    fun turnOffForUser(id: UserId): Boolean
}
