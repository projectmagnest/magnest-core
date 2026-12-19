package io.projectmagnest.core.setup.api

/** What other contexts may ask the setup context. */
interface SetupFacade {
    /** The installation type from the settings file. Never changes while the server runs. */
    fun installationType(): InstallationType
}
