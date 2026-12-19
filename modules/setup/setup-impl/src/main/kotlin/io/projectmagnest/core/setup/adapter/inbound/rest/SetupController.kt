package io.projectmagnest.core.setup.adapter.inbound.rest

import io.projectmagnest.core.openapi.setup.api.SetupApi
import io.projectmagnest.core.openapi.setup.model.CreateFirstAdminRequest
import io.projectmagnest.core.openapi.setup.model.FirstAdminCreated
import io.projectmagnest.core.openapi.setup.model.SetupStatus
import io.projectmagnest.core.setup.application.usecase.CompleteSetupCommand
import io.projectmagnest.core.setup.application.usecase.CompleteSetupUseCase
import io.projectmagnest.core.setup.application.usecase.GetSetupStatusQuery
import io.projectmagnest.core.setup.application.usecase.GetSetupStatusUseCase
import io.projectmagnest.core.users.api.NewAccount
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController

/** The setup page's API. `request` is Spring's request-scoped proxy of the current request. */
@RestController
class SetupController(
    private val getSetupStatus: GetSetupStatusUseCase,
    private val completeSetup: CompleteSetupUseCase,
    private val request: HttpServletRequest,
) : SetupApi {
    override fun getSetupStatus(): ResponseEntity<SetupStatus> {
        val status = getSetupStatus.execute(GetSetupStatusQuery(secureConnection = request.isSecure))
        return ResponseEntity.ok(
            SetupStatus(
                open = status.open,
                setupCodeRequired = status.setupCodeRequired,
                httpsRequired = status.httpsRequired,
                secureConnection = status.secureConnection,
            ),
        )
    }

    override fun createFirstAdmin(createFirstAdminRequest: CreateFirstAdminRequest): ResponseEntity<FirstAdminCreated> {
        val result =
            completeSetup.execute(
                CompleteSetupCommand(
                    setupCode = createFirstAdminRequest.setupCode,
                    account =
                        NewAccount(
                            username = createFirstAdminRequest.username,
                            displayName = createFirstAdminRequest.displayName,
                            password = createFirstAdminRequest.password,
                            email = createFirstAdminRequest.email,
                        ),
                    secureConnection = request.isSecure,
                    clientAddress = request.remoteAddr,
                    userAgent = request.getHeader(HttpHeaders.USER_AGENT),
                ),
            )
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .header(HttpHeaders.SET_COOKIE, result.sessionCookie.toSetCookieHeader())
            .body(
                FirstAdminCreated(
                    userId = result.admin.id.value,
                    username = result.admin.username,
                    displayName = result.admin.displayName,
                ),
            )
    }
}
