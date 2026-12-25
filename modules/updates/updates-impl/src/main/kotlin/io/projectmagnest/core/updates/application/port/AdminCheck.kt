package io.projectmagnest.core.updates.application.port

import java.util.UUID

/** Whether a user is an active admin right now (the role can change at any moment). */
fun interface AdminCheck {
    fun isActiveAdmin(userId: UUID): Boolean
}
