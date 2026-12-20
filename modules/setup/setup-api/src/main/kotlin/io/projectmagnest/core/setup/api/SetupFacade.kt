package io.projectmagnest.core.setup.api

/** What other contexts may ask the setup context. */
interface SetupFacade {
    /** The installation type from the settings file. Never changes while the server runs. */
    fun installationType(): InstallationType

    /**
     * Whether a request that sends a password must arrive over HTTPS (CORE-START-6): true on public servers.
     * The auth context gets the same answer through `auth-api`'s `HttpsRequirement`, provided by setup.
     */
    fun requiresHttps(): Boolean
}
