package io.projectmagnest.core.users.adapter.inbound.facade

import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.domain.User

/** A user as other contexts see it. */
internal fun User.toSummary() = UserSummary(id, username.value, displayName.value, roles)
