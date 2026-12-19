package io.projectmagnest.core.setup.application.port

import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserSummary

/** The users context creates the account (CORE-START-3). Runs inside the setup transaction. */
fun interface FirstAdminCreator {
    fun create(account: NewAccount): UserSummary
}
