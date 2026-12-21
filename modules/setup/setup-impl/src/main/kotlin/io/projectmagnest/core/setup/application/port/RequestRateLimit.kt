package io.projectmagnest.core.setup.application.port

import java.time.Duration

/** Counts requests per network address in a short window, e.g. identity proofs. In memory. */
fun interface RequestRateLimit {
    /** Counts one request of [addressKey]; returns how long it has to wait, or `null` if it may go ahead. */
    fun acquire(addressKey: String): Duration?
}
