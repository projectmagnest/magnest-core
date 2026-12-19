package io.projectmagnest.core.auth.api

import io.projectmagnest.core.users.api.UserId

/** Lets other contexts sign a user in, e.g. the setup page right after creating the first admin (CORE-START-3). */
interface WebSessionFacade {
    /**
     * Starts a browser session for [userId] and returns the cookie the caller must send back. Joins the caller's
     * transaction.
     *
     * @param browser the request's `User-Agent`, shown later in the list of signed-in browsers.
     * @param secure whether the request arrived over HTTPS; the cookie is then marked `Secure`.
     */
    fun startSession(
        userId: UserId,
        browser: String?,
        secure: Boolean,
    ): SessionCookie
}
