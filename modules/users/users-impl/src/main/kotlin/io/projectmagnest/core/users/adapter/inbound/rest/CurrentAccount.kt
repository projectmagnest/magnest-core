package io.projectmagnest.core.users.adapter.inbound.rest

import io.projectmagnest.core.users.api.AccountPrincipal
import org.springframework.security.core.context.SecurityContextHolder

/**
 * The signed-in user of this request. Security lets only signed-in requests reach the endpoints that call it, and
 * only admins reach everything under `/api/v1/admin/`.
 */
internal fun currentAccount(): AccountPrincipal =
    SecurityContextHolder.getContext().authentication?.principal as? AccountPrincipal
        ?: error("Signed-in request without an AccountPrincipal")
