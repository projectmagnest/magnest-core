package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.domain.AccessToken
import io.projectmagnest.core.auth.domain.AppTokenInvalidException
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/** What an app does with its own token (CORE-AUTH-7): see whose it is, and sign itself out (EXT-CONN-5). */
open class ManageAppTokenUseCase(
    private val tokens: AccessTokenRepository,
) {
    /** The token of the request. It was just authenticated; if it was ended in between, the answer is 401. */
    @Transactional(readOnly = true)
    open fun find(
        userId: UUID,
        tokenId: UUID,
    ): AccessToken = tokens.findByUser(userId).firstOrNull { it.id == tokenId } ?: throw AppTokenInvalidException()

    /** Ends the token of the request. Sending it twice changes nothing. */
    @Transactional
    open fun revoke(tokenId: UUID) {
        tokens.delete(tokenId)
    }
}
