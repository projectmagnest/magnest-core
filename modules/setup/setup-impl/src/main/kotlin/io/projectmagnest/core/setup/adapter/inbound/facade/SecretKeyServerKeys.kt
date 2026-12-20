package io.projectmagnest.core.setup.adapter.inbound.facade

import io.projectmagnest.core.auth.api.ServerKeys
import io.projectmagnest.core.setup.domain.ServerSecretKey
import org.springframework.stereotype.Component

/** Gives the auth context keys derived from the server's secret key (CORE-START-1), never the key itself. */
@Component
class SecretKeyServerKeys(
    private val secretKey: ServerSecretKey,
) : ServerKeys {
    override fun derive(purpose: String): ByteArray = secretKey.derive(purpose)
}
