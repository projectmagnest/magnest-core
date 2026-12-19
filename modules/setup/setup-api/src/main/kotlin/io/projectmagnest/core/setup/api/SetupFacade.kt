package io.projectmagnest.core.setup.api

/** What other contexts may ask the setup context. */
interface SetupFacade {
    /** The installation type from the settings file. Never changes while the server runs. */
    fun installationType(): InstallationType

    /**
     * Whether a request that sends a password must arrive over HTTPS (CORE-START-6): true on public servers.
     * Signing in (CORE-AUTH-1) asks this too.
     */
    fun requiresHttps(): Boolean
}
