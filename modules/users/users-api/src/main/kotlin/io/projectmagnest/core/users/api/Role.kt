package io.projectmagnest.core.users.api

/** Server roles. Every user is a [MEMBER]; [ADMIN] is an extra role on top. */
enum class Role {
    ADMIN,
    MEMBER,
}
