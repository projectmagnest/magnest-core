package io.projectmagnest.core.auth.domain

import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.ForbiddenException
import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.common.error.RuleViolationException
import io.projectmagnest.core.common.error.ServerFaultException
import io.projectmagnest.core.common.error.TooManyAttemptsException
import io.projectmagnest.core.common.error.UnauthenticatedException
import java.time.Duration

/**
 * The login or the password is wrong, or the account may not sign in. One answer for all of them, so nobody can find
 * out which users exist (CORE-AUTH-1).
 */
class WrongLoginException : UnauthenticatedException("auth.wrong-login", "The login or the password is wrong.")

/** Too many wrong attempts for this account from this network address (CORE-AUTH-2). */
class TooManySignInAttemptsException(
    retryAfter: Duration,
) : TooManyAttemptsException("auth.too-many-attempts", "Too many wrong attempts; wait and try again.", retryAfter)

/** A public server accepts passwords only over HTTPS (CORE-START-6). */
class HttpsRequiredException :
    ForbiddenException("auth.https-required", "This server is public; signing in works only over HTTPS.")

/** The second factor code or recovery code is wrong while signing in (CORE-AUTH-5, 6). */
class WrongSignInCodeException : UnauthenticatedException("auth.wrong-code", "The code is not right.")

/** The password step is missing or older than 5 minutes; sign in again (CORE-AUTH-5). */
class SignInExpiredException : UnauthenticatedException("auth.sign-in-expired", "Start signing in again.")

/** A code typed in the security settings is wrong (CORE-AUTH-4). */
class WrongCodeException : RuleViolationException("auth.wrong-code", "The code is not right.")

/** The password asked for again is wrong (CORE-AUTH-4, 6, 9). */
class WrongPasswordException : RuleViolationException("auth.wrong-password", "The password is not right.")

class SecondFactorAlreadyOnException :
    ConflictException("auth.second-factor-already-on", "The second factor is on already.")

class NoSecondFactorSetupException :
    ConflictException("auth.no-second-factor-setup", "Start adding the authenticator app first.")

class SecondFactorOffException : ConflictException("auth.second-factor-off", "The second factor is off.")

/** No such device of this user (CORE-AUTH-8); other users' devices look the same as missing ones. */
class DeviceNotFoundException : NotFoundException("auth.device-not-found", "No such device.")

/**
 * The stored authenticator app secret cannot be decrypted: the server's secret key is not the one it was stored
 * with, or the value was changed. Not the user's fault, so not counted as a wrong code. Recovery codes still work,
 * and an admin can turn the second factor off (CORE-USER-8, CORE-AUTH-12).
 */
class SecondFactorUnreadableException(
    cause: Throwable,
) : ServerFaultException(
        "auth.second-factor-unreadable",
        "The authenticator app secret cannot be read with this server's secret key.",
        cause,
    )
