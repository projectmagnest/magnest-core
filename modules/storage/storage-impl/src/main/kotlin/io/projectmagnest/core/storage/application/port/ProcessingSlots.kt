package io.projectmagnest.core.storage.application.port

/**
 * Runs CPU-heavy image work on a bounded number of threads, so that many uploads at once cannot use up the server
 * (PRD: image processing never on request threads). The caller waits for the result.
 */
interface ProcessingSlots {
    fun <T> run(work: () -> T): T
}
