package io.projectmagnest.core.users.domain

import io.projectmagnest.core.common.error.RuleViolationException

/** Used to sign in. Trimmed, 1 to 64 characters, no @ sign (never mistaken for an email), no spaces. */
@JvmInline
value class Username private constructor(
    val value: String,
) {
    companion object {
        const val MAX_LENGTH = 64

        fun of(raw: String): Username {
            val value = raw.trim()
            val allowedCharacters = value.none { it == '@' || it.isWhitespace() }
            if (value.isEmpty() || value.length > MAX_LENGTH || !allowedCharacters) {
                throw InvalidAccountDetailsException("users.username-invalid", "The username is not valid.")
            }
            return Username(value)
        }
    }
}

/** Shown to other people. Trimmed, 1 to 100 characters. */
@JvmInline
value class DisplayName private constructor(
    val value: String,
) {
    companion object {
        const val MAX_LENGTH = 100

        fun of(raw: String): DisplayName {
            val value = raw.trim()
            if (value.isEmpty() || value.length > MAX_LENGTH) {
                throw InvalidAccountDetailsException("users.display-name-invalid", "The display name is not valid.")
            }
            return DisplayName(value)
        }
    }
}

/** Optional second login. Only a basic shape check: something@something.something, no spaces. */
@JvmInline
value class EmailAddress private constructor(
    val value: String,
) {
    companion object {
        const val MAX_LENGTH = 254
        private val SHAPE = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")

        /** `null` or blank means "no email address". */
        fun ofOptional(raw: String?): EmailAddress? {
            val value = raw?.trim().orEmpty()
            if (value.isEmpty()) return null
            if (value.length > MAX_LENGTH || !SHAPE.matches(value)) {
                throw InvalidAccountDetailsException("users.email-invalid", "The email address is not valid.")
            }
            return EmailAddress(value)
        }
    }
}

/**
 * A password as typed. There are no rules for how it must look (PRD: a second factor is recommended instead),
 * except that it is not empty. The upper limit only protects the hashing from huge inputs.
 */
class Password private constructor(
    val value: String,
) {
    override fun toString(): String = "Password(***)"

    companion object {
        const val MAX_LENGTH = 1024

        fun of(raw: String): Password {
            if (raw.isEmpty() || raw.length > MAX_LENGTH) {
                throw InvalidAccountDetailsException("users.password-invalid", "The password is not valid.")
            }
            return Password(raw)
        }
    }
}

/** Input that breaks one of the rules above. The code names the field. */
class InvalidAccountDetailsException(
    code: String,
    message: String,
) : RuleViolationException(code, message)
