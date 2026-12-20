package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.TooManySignInAttemptsException
import io.projectmagnest.core.common.net.NetworkAddress
import java.time.Clock

/**
 * Slows down guessing of anything secret: passwords, second factor codes, recovery codes (CORE-AUTH-2). Counts per
 * [LoginKey] and network address (IPv6 per /64). Runs inside the caller's transaction, which must not roll back when
 * it then reports the wrong answer (`noRollbackFor`), or the count would be lost.
 */
class CountFailedAttemptsUseCase(
    private val store: FailedSignInStore,
    private val clock: Clock,
) {
    /**
     * Refuses with [TooManySignInAttemptsException] while (key, address) has to wait, **before** [check] runs; then
     * runs [check] and counts a wrong answer or forgets the count after a right one. Returns what [check] said.
     */
    fun attempt(
        key: LoginKey,
        clientAddress: String,
        check: () -> Boolean,
    ): Boolean {
        val now = clock.instant()
        val address = NetworkAddress.parse(clientAddress)?.attemptKey() ?: clientAddress
        val attempts = store.lock(key, address, now)
        attempts.waitLeft(now)?.let { throw TooManySignInAttemptsException(it) }
        val right = check()
        if (right) store.clear(key, address) else store.save(key, address, attempts.afterFailure(now), now)
        return right
    }
}
