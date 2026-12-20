package io.projectmagnest.core.storage.adapter.outbound.image

import io.projectmagnest.core.storage.application.port.ProcessingSlots
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * [ProcessingSlots] on a fixed pool of platform threads. libvips works in native code: on virtual threads such calls
 * would hold on to their carrier threads, so the request's virtual thread only waits here.
 */
class ThreadPoolProcessingSlots(
    threads: Int,
) : ProcessingSlots,
    AutoCloseable {
    private val counter = AtomicInteger()
    private val pool: ExecutorService =
        Executors.newFixedThreadPool(threads) { work ->
            Thread(work, "image-processing-${counter.incrementAndGet()}").apply { isDaemon = true }
        }

    override fun <T> run(work: () -> T): T =
        try {
            pool.submit<T> { work() }.get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }

    override fun close() = pool.shutdown()
}
