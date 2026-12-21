package io.projectmagnest.core.auth.api

import io.projectmagnest.core.users.api.UserId

/** Lets other parts of the server end access: browsers (web sessions) and apps (access tokens). */
interface AccessFacade {
    /**
     * Signs [userId] out of every browser, app and extension, e.g. when the admin command restores access for a
     * locked-out admin (CORE-AUTH-12). Joins the caller's transaction.
     */
    fun signOutEverywhere(userId: UserId)

    /**
     * Ends the access tokens of every user, e.g. when the server's identity is lost and a new one is created: apps
     * would no longer recognize the server and have to connect again anyway. Returns how many were ended.
     */
    fun revokeAllAppTokens(): Int
}
