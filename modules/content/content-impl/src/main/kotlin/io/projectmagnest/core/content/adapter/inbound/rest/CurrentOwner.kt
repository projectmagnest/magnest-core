package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.users.api.AccountPrincipal
import org.springframework.security.core.context.SecurityContextHolder
import java.util.UUID

/** The signed-in user, owner of everything content answers. Every content endpoint needs sign-in. */
internal fun currentOwner(): UUID = currentAccount().userId.value

/** Whether the signed-in user has the Admin role now (only for what admins see more of, never for ownership). */
internal fun currentUserIsAdmin(): Boolean = currentAccount().isAdmin

private fun currentAccount(): AccountPrincipal =
    SecurityContextHolder.getContext().authentication?.principal as? AccountPrincipal
        ?: error("Signed-in request without an AccountPrincipal")
