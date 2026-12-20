package io.projectmagnest.core.setup.application.port

import io.projectmagnest.core.common.throttle.FailedAttempts

/** Wrong setup codes per network address (CORE-START-4). In memory; a restart forgets them with the old code. */
interface SetupAttemptStore {
    fun get(addressKey: String): FailedAttempts

    fun put(
        addressKey: String,
        attempts: FailedAttempts,
    )

    fun remove(addressKey: String)
}
