package io.projectmagnest.core.app.command

import io.projectmagnest.core.auth.api.AccessFacade
import io.projectmagnest.core.auth.api.SecondFactorFacade
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component
import java.io.PrintStream
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * `magnest-admin reset-admin <username> [--turn-off-second-factor]` (CORE-AUTH-12): a reset link for an admin who
 * can no longer sign in, made on the server itself and never over the network. Prints only the path of the link,
 * because the server may not know the address it is reached at. Signs the admin out of every browser, app and
 * extension at once.
 */
@Component
class ResetAdminCommand(
    private val users: UsersFacade,
    private val recovery: AccountRecoveryFacade,
    private val secondFactors: SecondFactorFacade,
    private val access: AccessFacade,
) {
    /** Returns the exit code: 0 done, 1 no such admin, 2 wrong usage. */
    fun run(
        arguments: List<String>,
        out: PrintStream,
    ): Int {
        val username = usernameIn(arguments)
        val admin = username?.let(users::findActiveUserByUsername)?.takeIf { Role.ADMIN in it.roles }
        val exitCode =
            when {
                username == null -> {
                    out.println(USAGE)
                    WRONG_USAGE
                }

                admin == null -> {
                    out.println("There is no active admin with the username \"$username\".")
                    NO_SUCH_ADMIN
                }

                else -> {
                    reset(admin, turnOffSecondFactor = TURN_OFF_OPTION in arguments, out)
                    0
                }
            }
        if (exitCode != 0) printAdmins(out)
        return exitCode
    }

    /** The one username, if the arguments are a username and known options. */
    private fun usernameIn(arguments: List<String>): String? {
        val (options, names) = arguments.partition { it.startsWith("--") }
        return names.singleOrNull()?.takeIf { options.all { it == TURN_OFF_OPTION } }
    }

    private fun reset(
        admin: UserSummary,
        turnOffSecondFactor: Boolean,
        out: PrintStream,
    ) {
        if (turnOffSecondFactor) {
            val wasOn = secondFactors.turnOffForUser(admin.id)
            out.println(
                if (wasOn) "The second factor of ${admin.username} is now off." else "The second factor was off.",
            )
        }
        // Whoever may have the admin's access is locked out at once, apps and extensions included (CORE-AUTH-12).
        access.signOutEverywhere(admin.id)
        out.println("Every browser, app and extension of ${admin.username} is signed out.")
        val link = recovery.createResetLink(admin.id, createdBy = null)
        out.println("Reset link for ${admin.username}, valid until ${EXPIRY_FORMAT.format(link.expiresAt)} UTC:")
        out.println()
        out.println("    ${link.path}")
        out.println()
        out.println("Open it at the address you use for Magnest, for example https://magnest.example.org${link.path}")
        out.println("It works once. Setting the new password signs out every browser.")
    }

    private fun printAdmins(out: PrintStream) {
        val admins = users.listActiveAdmins().joinToString(", ") { it.username }
        out.println(if (admins.isEmpty()) "This server has no active admin." else "Admins: $admins")
    }

    companion object {
        const val NAME = "reset-admin"
        const val TURN_OFF_OPTION = "--turn-off-second-factor"
        const val NO_SUCH_ADMIN = 1
        const val WRONG_USAGE = 2
        const val USAGE = "Usage: magnest-admin reset-admin <username> [--turn-off-second-factor]"
        private val EXPIRY_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC)
    }
}
