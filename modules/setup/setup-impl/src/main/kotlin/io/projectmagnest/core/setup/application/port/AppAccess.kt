package io.projectmagnest.core.setup.application.port

/** The auth context, as far as a new server identity needs it. */
fun interface AppAccess {
    /** Ends every app and extension token on the server. Returns how many. */
    fun revokeAllAppTokens(): Int
}
