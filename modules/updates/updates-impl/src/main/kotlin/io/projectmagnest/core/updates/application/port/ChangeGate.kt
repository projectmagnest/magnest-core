package io.projectmagnest.core.updates.application.port

/** Refuses every change in the whole server while the copy before an update is made (CORE-UPD-8). */
interface ChangeGate {
    fun refuseChanges()

    fun allowChanges()

    fun changesRefused(): Boolean
}
