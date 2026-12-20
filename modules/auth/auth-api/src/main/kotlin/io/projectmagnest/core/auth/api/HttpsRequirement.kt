package io.projectmagnest.core.auth.api

/**
 * Whether requests that send a password must arrive over HTTPS (CORE-START-6): true on public servers.
 *
 * The setup context knows the installation type and provides the bean; auth asks it before signing anyone in.
 * It lives here and not in `setup-api` because setup already depends on auth, and contexts must not depend on each
 * other in a circle (rule A12).
 */
fun interface HttpsRequirement {
    fun requiresHttps(): Boolean
}
