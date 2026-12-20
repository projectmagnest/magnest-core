package io.projectmagnest.core.auth.api

/**
 * Keys derived from the server's secret key (CORE-START-1), one per purpose, so one key never serves two uses. Auth
 * encrypts second factor secrets with one of them.
 *
 * Provided by the setup context, which owns the secret key file. It lives here, not in `setup-api`, for the same
 * reason as [HttpsRequirement]: setup depends on auth, so auth must not depend on setup (rule A12).
 */
fun interface ServerKeys {
    /** 32 bytes, always the same for the same [purpose] as long as the secret key file is the same. */
    fun derive(purpose: String): ByteArray
}
