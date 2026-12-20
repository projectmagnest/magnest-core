package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.api.MagnestPrincipal
import org.springframework.security.core.context.SecurityContextHolder

/** The signed-in user of this request. Security lets only signed-in requests reach the endpoints that call it. */
internal fun currentPrincipal(): MagnestPrincipal =
    SecurityContextHolder.getContext().authentication?.principal as? MagnestPrincipal
        ?: error("Signed-in request without a MagnestPrincipal")
