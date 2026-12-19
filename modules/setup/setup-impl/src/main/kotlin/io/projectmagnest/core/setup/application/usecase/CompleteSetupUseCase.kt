package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.auth.api.SessionCookie
import io.projectmagnest.core.setup.application.port.FirstAdminCreator
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.application.port.SessionStarter
import io.projectmagnest.core.setup.domain.SetupAlreadyCompletedException
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserSummary
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

/**
 * The setup page's form: creates the first admin and signs them in (CORE-START-3).
 *
 * In this order: HTTPS on a public server (CORE-START-6); lock the installation row so that two requests run one
 * after the other, and refuse once setup is completed (CORE-START-5); the setup code on a public server, with wrong
 * codes slowed down per address (CORE-START-4); then the account, the "completed" mark and the session, all in one
 * transaction.
 */
open class CompleteSetupUseCase(
    private val access: CheckSetupAccessUseCase,
    private val repository: InstallationRepository,
    private val firstAdmin: FirstAdminCreator,
    private val sessions: SessionStarter,
    private val clock: Clock,
) {
    @Transactional
    open fun execute(command: CompleteSetupCommand): CompleteSetupResult {
        access.checkConnection(command.secureConnection)
        val installation = checkNotNull(repository.lockForSetup()) { "The installation is recorded on start" }
        if (!installation.isSetupOpen) throw SetupAlreadyCompletedException()
        access.checkCode(command.setupCode, command.clientAddress)

        val admin = firstAdmin.create(command.account)
        repository.markSetupCompleted(clock.instant())
        val cookie = sessions.start(admin.id, command.userAgent, command.secureConnection)
        return CompleteSetupResult(admin, cookie)
    }
}

data class CompleteSetupCommand(
    val setupCode: String?,
    val account: NewAccount,
    val secureConnection: Boolean,
    /** The visitor's address, after trusted-proxy handling; wrong codes are counted per address. */
    val clientAddress: String,
    val userAgent: String?,
)

data class CompleteSetupResult(
    val admin: UserSummary,
    val sessionCookie: SessionCookie,
)
