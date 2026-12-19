package io.projectmagnest.core.users.api

import java.util.UUID

/** Id of a Magnest user. Other contexts store it to refer to a user (no foreign keys across schemas). */
@JvmInline
value class UserId(
    val value: UUID,
) {
    override fun toString(): String = value.toString()
}
