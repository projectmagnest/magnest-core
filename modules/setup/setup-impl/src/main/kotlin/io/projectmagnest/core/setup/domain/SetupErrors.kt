package io.projectmagnest.core.setup.domain

import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.ForbiddenException
import io.projectmagnest.core.common.error.RuleViolationException
import io.projectmagnest.core.common.error.TooManyAttemptsException
import java.time.Duration

/** The first admin exists; the setup page is closed for good (CORE-START-5). */
class SetupAlreadyCompletedException :
    ConflictException("setup.already-completed", "Setup is completed; the first admin exists already.")

/** A public server accepts setup only over HTTPS (CORE-START-6). */
class HttpsRequiredException :
    ForbiddenException("setup.https-required", "This server is public; setup works only over HTTPS.")

/** The setup code is missing or wrong (CORE-START-4). */
class WrongSetupCodeException : RuleViolationException("setup.wrong-code", "The setup code is not right.")

/** Too many wrong setup codes from this address (CORE-START-4). */
class TooManySetupAttemptsException(
    retryAfter: Duration,
) : TooManyAttemptsException("setup.too-many-attempts", "Too many wrong setup codes; wait and try again.", retryAfter)
