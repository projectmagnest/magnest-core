package io.projectmagnest.core.setup.application.port

/** The version of the running server build. */
fun interface ServerVersionProvider {
    fun serverVersion(): String
}
