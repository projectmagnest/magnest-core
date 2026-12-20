package io.projectmagnest.core.users.api

/**
 * Asks a signed-in user for their password again before a sensitive change of their account (CORE-USER-11: the email
 * address). Implemented by the auth context: wrong answers count like wrong sign-ins of the account (CORE-AUTH-2),
 * so an open browser cannot be used to guess the password.
 */
fun interface PasswordConfirmation {
    /**
     * Whether [password] is the password of [user]. Counts a wrong answer in the caller's transaction, so the caller
     * must not roll back because of it. While the account has to wait, throws `auth.too-many-attempts` (429) without
     * checking.
     */
    fun confirm(
        user: UserId,
        password: String,
        clientAddress: String,
    ): Boolean
}
