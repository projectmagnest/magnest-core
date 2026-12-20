package io.projectmagnest.core.users.api

/**
 * What happened to an account, for other contexts. Published inside the transaction of the change and handled
 * synchronously there (`@EventListener`): a listener that fails rolls the change back, so, for example, a disabled
 * user never keeps a session.
 */
sealed interface UserEvent {
    val userId: UserId
}

/** An admin disabled the account (CORE-USER-9): sign the user out everywhere. Content and shares stay. */
data class UserDisabled(
    override val userId: UserId,
) : UserEvent

/** An admin enabled the account again (CORE-USER-9). */
data class UserEnabled(
    override val userId: UserId,
) : UserEvent

/**
 * An admin deleted the account (CORE-USER-10): sign the user out everywhere; the user's content and shares disappear
 * for everyone at once, but stay stored for 30 days in case the account is restored. Copies other people saved stay.
 */
data class UserDeleted(
    override val userId: UserId,
) : UserEvent

/** An admin restored a deleted account within 30 days: its content and shares come back (CORE-USER-10). */
data class UserRestored(
    override val userId: UserId,
) : UserEvent

/**
 * The account was deleted 30 days ago and is removed for good now (CORE-USER-10): remove everything kept for it.
 * Published before the account's row is removed; its username and email address are free afterwards.
 */
data class UserPurged(
    override val userId: UserId,
) : UserEvent
