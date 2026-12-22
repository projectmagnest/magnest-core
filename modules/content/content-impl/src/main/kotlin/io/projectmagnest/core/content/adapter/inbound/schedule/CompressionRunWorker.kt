package io.projectmagnest.core.content.adapter.inbound.schedule

import io.projectmagnest.core.content.application.port.CompressionRunLauncher
import io.projectmagnest.core.content.application.usecase.BackfillStorageDetailsUseCase
import io.projectmagnest.core.content.application.usecase.RunCompressionUseCase
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Works through compression runs in the background (CORE-COMP-4): a virtual thread per run, which waits for the
 * limited processing threads of storage like any upload. After a start, runs a restart interrupted go on, and images
 * saved before compression was recorded get their details ([BackfillStorageDetailsUseCase]).
 */
@Component
class CompressionRunWorker(
    private val run: RunCompressionUseCase,
    private val backfill: BackfillStorageDetailsUseCase,
) : CompressionRunLauncher {
    private val log = LoggerFactory.getLogger(javaClass)
    private val active = ConcurrentHashMap.newKeySet<UUID>()

    override fun launch(run: UUID) {
        if (!active.add(run)) return
        Thread.ofVirtual().name("compression-run-$run").start {
            try {
                this.run.execute(run)
            } catch (
                @Suppress("TooGenericExceptionCaught") e: RuntimeException,
            ) {
                // The run stays running and goes on after the next start.
                log.error("Compression run {} stopped", run, e)
            } finally {
                active.remove(run)
            }
        }
    }

    /** Not for a server command (`magnest.command`), which runs no jobs. */
    @EventListener(ApplicationReadyEvent::class, condition = NO_COMMAND)
    fun afterStart() {
        val known = backfill.execute()
        if (known > 0) log.info("Recorded how {} images saved before are stored", known)
        run.interrupted().forEach(::launch)
    }

    private companion object {
        const val NO_COMMAND = "#root.event.applicationContext.environment.getProperty('magnest.command', '') == ''"
    }
}
