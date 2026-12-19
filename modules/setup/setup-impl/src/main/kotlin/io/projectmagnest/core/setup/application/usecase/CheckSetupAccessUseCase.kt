package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.common.net.NetworkAddress
import io.projectmagnest.core.setup.application.port.SetupAttemptStore
import io.projectmagnest.core.setup.application.port.SetupCodeProvider
import io.projectmagnest.core.setup.domain.HttpsRequiredException
import io.projectmagnest.core.setup.domain.InstallationSettings
import io.projectmagnest.core.setup.domain.TooManySetupAttemptsException
import io.projectmagnest.core.setup.domain.WrongSetupCodeException
import java.time.Clock

/**
 * Who may submit the setup page. Part of [CompleteSetupUseCase], which calls the two checks at different points:
 * the connection before it locks the installation, the code after it knows that setup is still open.
 */
class CheckSetupAccessUseCase(
    private val settings: InstallationSettings,
    private val setupCode: SetupCodeProvider,
    private val attempts: SetupAttemptStore,
    private val clock: Clock,
) {
    /** A public server accepts the setup page only over HTTPS (CORE-START-6). */
    fun checkConnection(secureConnection: Boolean) {
        if (settings.refusesConnection(secureConnection)) throw HttpsRequiredException()
    }

    /**
     * A public server needs the setup code from the log; wrong codes are slowed down per network address
     * (CORE-START-4). A home server needs no code.
     */
    fun checkCode(
        code: String?,
        clientAddress: String,
    ) {
        if (!settings.requiresSetupCode) return
        val key = NetworkAddress.parse(clientAddress)?.attemptKey() ?: clientAddress
        val now = clock.instant()
        val failed = attempts.get(key)
        failed.waitLeft(now)?.let { throw TooManySetupAttemptsException(it) }
        if (!setupCode.current().matches(code)) {
            attempts.put(key, failed.afterFailure(now))
            throw WrongSetupCodeException()
        }
        attempts.remove(key)
    }
}
