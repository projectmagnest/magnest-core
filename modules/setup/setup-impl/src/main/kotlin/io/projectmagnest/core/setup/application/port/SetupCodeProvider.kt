package io.projectmagnest.core.setup.application.port

import io.projectmagnest.core.setup.domain.SetupCode

/** The setup code of this run of the server. Created once per start and kept only in memory (CORE-START-4). */
fun interface SetupCodeProvider {
    fun current(): SetupCode
}
