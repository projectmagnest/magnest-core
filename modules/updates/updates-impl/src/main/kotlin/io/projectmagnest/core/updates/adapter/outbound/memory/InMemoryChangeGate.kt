package io.projectmagnest.core.updates.adapter.outbound.memory

import io.projectmagnest.core.updates.api.UpdateInProgress
import io.projectmagnest.core.updates.application.port.ChangeGate
import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicBoolean

/**
 * In memory on purpose: changes are refused only while this process makes the copy and until it is stopped. A
 * restart, also one that ends an update, always allows changes again.
 */
@Component
class InMemoryChangeGate :
    ChangeGate,
    UpdateInProgress {
    private val refused = AtomicBoolean(false)

    override fun refuseChanges() = refused.set(true)

    override fun allowChanges() = refused.set(false)

    override fun changesRefused(): Boolean = refused.get()
}
