package io.projectmagnest.core.users

import io.projectmagnest.core.common.error.TooManyAttemptsException
import io.projectmagnest.core.users.api.PasswordConfirmation
import io.projectmagnest.core.users.api.UserId
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Stands in for auth: [password] is everyone's password; wrong answers are recorded, and after [blockAfter] of them
 * the account has to wait, as auth would answer.
 */
@Component
class FakePasswordConfirmation : PasswordConfirmation {
    var password = "pw"
    var blockAfter = Int.MAX_VALUE
    val wrong = CopyOnWriteArrayList<UserId>()

    override fun confirm(
        user: UserId,
        password: String,
        clientAddress: String,
    ): Boolean {
        if (wrong.count { it == user } >= blockAfter) throw FakeWait()
        val right = password == this.password
        if (!right) wrong += user
        return right
    }

    class FakeWait : TooManyAttemptsException("auth.too-many-attempts", "Wait.", Duration.ofSeconds(30))
}
