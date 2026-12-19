package io.projectmagnest.core.setup.adapter.outbound.memory

import io.projectmagnest.core.setup.application.port.SetupCodeProvider
import io.projectmagnest.core.setup.domain.SetupCode
import org.springframework.stereotype.Component

/** One random setup code per start, in memory only: a restart makes the old one invalid (CORE-START-4). */
@Component
class RandomSetupCodeProvider : SetupCodeProvider {
    private val code = SetupCode.generate()

    override fun current(): SetupCode = code
}
