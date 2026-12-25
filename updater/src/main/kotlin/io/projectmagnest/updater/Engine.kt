package io.projectmagnest.updater

import java.time.Clock
import java.time.Duration
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The steps of an update, as Magnest asks for them (updater/docs/index.md):
 *
 * 1. [download]: pull the new Magnest and updater images and check that they are official (Magnest keeps running).
 * 2. Magnest makes its copy, then [switchTo]: check the copy, write the new version into `.env`, recreate Magnest.
 * 3. Wait up to 5 minutes for the new version to be healthy. Then the updater updates itself.
 * 4. If it does not get there: keep its log, write the old version back into `.env`, ask for the copy to be restored
 *    and recreate the old version, again waiting up to 5 minutes.
 *
 * The state is saved before every step; [resume] continues after a restart of the updater or of the whole server.
 * Every step can run twice without harm. Volumes, media and images are never removed.
 */
class Engine(
    private val store: StateStore,
    private val env: EnvFile,
    private val docker: Docker,
    private val copies: Copies,
    private val clock: Clock = Clock.systemUTC(),
    private val timing: Timing = Timing(),
    private val background: (Runnable) -> Unit = { Thread.ofVirtual().name("update").start(it) },
    private val ownVersion: String = BuildInfo.VERSION,
) {
    data class Timing(
        val wait: Duration = WAIT,
        val poll: Duration = POLL,
        val sleep: (Duration) -> Unit = { Thread.sleep(it) },
    )

    /** Accepted, or refused with an HTTP status and a stable code. */
    data class Answer(
        val status: Int,
        val code: String? = null,
        val message: String? = null,
    ) {
        companion object {
            val ACCEPTED = Answer(HTTP_ACCEPTED)

            fun refused(
                status: Int,
                code: String,
                message: String,
            ) = Answer(status, code, message)

            fun bad(message: String) = refused(BAD_REQUEST, "updater.bad-request", message)

            fun busy(phase: Phase) = refused(CONFLICT, "updater.busy", "The updater is busy: ${phase.wire}")
        }
    }

    private val lock = ReentrantLock()

    @Volatile
    private var state: UpdaterState = store.load()

    fun status(): UpdaterState = state

    fun download(
        runId: String?,
        version: String?,
    ): Answer =
        lock.withLock {
            val current = env.version()
            val refusal =
                when {
                    !Rules.isRunId(runId) || !Rules.isVersion(version) -> Answer.bad("A run id and a release version")

                    state.phase.busy -> Answer.busy(state.phase)

                    !Rules.isVersion(
                        current,
                    ) -> Answer.refused(UNPROCESSABLE, "updater.not-a-release", "MAGNEST_VERSION is $current")

                    !Rules.isNewer(
                        version!!,
                        current!!,
                    ) -> Answer.refused(UNPROCESSABLE, "updater.not-newer", "$version is not newer than $current")

                    else -> null
                }
            refusal ?: run {
                save(UpdaterState(Phase.DOWNLOADING, runId, fromVersion = current, toVersion = version))
                background.invoke { pullAndCheck() }
                Answer.ACCEPTED
            }
        }

    fun switchTo(
        runId: String?,
        version: String?,
        copyId: String?,
    ): Answer =
        lock.withLock {
            val refusal =
                when {
                    !Rules.isRunId(runId) || !Rules.isVersion(version) || !Rules.isCopyId(copyId) -> {
                        Answer.bad("A run id, a release version and a copy id")
                    }

                    state.phase.busy -> {
                        Answer.busy(state.phase)
                    }

                    state.phase != Phase.DOWNLOADED || state.runId != runId || state.toVersion != version -> {
                        Answer.refused(
                            CONFLICT,
                            "updater.not-downloaded",
                            "$version was not downloaded for this update",
                        )
                    }

                    else -> {
                        switchRefusal(copyId!!)
                    }
                }
            refusal ?: run {
                save(state.copy(phase = Phase.SWITCHING, copyId = copyId, errorCode = null, details = emptyList()))
                background.invoke { switchAndWait() }
                Answer.ACCEPTED
            }
        }

    private fun switchRefusal(copyId: String): Answer? {
        val from = state.fromVersion!!
        val to = state.toVersion!!
        return copies.problem(copyId, from)?.let { Answer.refused(UNPROCESSABLE, "updater.copy-invalid", it) }
            ?: env.version().takeIf { it != from }?.let {
                Answer.refused(CONFLICT, "updater.installation-changed", "MAGNEST_VERSION is $it now, not $from")
            }
            ?: docker.composeImage(Rules.MAGNEST).takeIf { it != Rules.magnestImage(from) }?.let {
                Answer.refused(
                    UNPROCESSABLE,
                    "updater.unexpected-image",
                    "compose.yaml runs $it, not ${Rules.magnestImage(from)}",
                )
            }
            ?: Rules.magnestImage(to).takeIf { !docker.isOfficial(it, to) }?.let {
                Answer.refused(CONFLICT, "updater.not-downloaded", "$it is not here or not official")
            }
    }

    /** Continues what a restart interrupted (the table in updater/docs/index.md). */
    fun resume() {
        val at = state
        when (at.phase) {
            Phase.DOWNLOADING -> {
                save(
                    at.copy(
                        phase = Phase.INTERRUPTED,
                        details = listOf("The updater stopped during the download; nothing changed"),
                    ),
                )
            }

            Phase.SWITCHING, Phase.WAITING -> {
                background.invoke { switchAndWait() }
            }

            Phase.ROLLING_BACK -> {
                background.invoke { goBack() }
            }

            Phase.SUCCEEDED -> {
                updateSelfIfOlder()
            }

            // Nothing runs in these phases.
            else -> {}
        }
    }

    private fun pullAndCheck() {
        val version = state.toVersion!!
        val images = listOf(Rules.magnestImage(version), Rules.updaterImage(version))
        val failure =
            images.firstNotNullOfOrNull { image ->
                docker.pull(image)?.let {
                    "updater.pull-failed" to
                        listOf("$image could not be downloaded") + lastLines(it)
                }
                    ?: (
                        if (docker.isOfficial(image, version)) {
                            null
                        } else {
                            "updater.not-official" to
                                listOf("$image is not an official Magnest image")
                        }
                    )
            }
        save(
            if (failure == null) {
                state.copy(phase = Phase.DOWNLOADED)
            } else {
                state.copy(phase = Phase.FAILED, errorCode = failure.first, details = failure.second)
            },
        )
    }

    private fun switchAndWait() {
        val to = state.toVersion!!
        if (state.phase == Phase.SWITCHING) {
            env.setVersion(to)
            save(state.copy(phase = Phase.WAITING))
        }
        val problem = docker.composeUp(Rules.MAGNEST)?.let { lastLines(it) } ?: waitFor(to)
        if (problem == null) {
            save(state.copy(phase = Phase.SUCCEEDED, details = emptyList()))
            updateSelfIfOlder()
        } else {
            val log = docker.logTail(Rules.MAGNEST, LOG_LINES)
            save(state.copy(phase = Phase.ROLLING_BACK, details = problem + log))
            goBack()
        }
    }

    private fun goBack() {
        val from = state.fromVersion!!
        env.setVersion(from)
        // The old version runs: either it never stopped (Compose failed before replacing it) or, after a restart of
        // the updater, it came back and restored the copy already. A second request would restore the copy again at
        // its next start and lose what was changed since.
        if (docker.container(Rules.MAGNEST)?.let { it.healthy && it.version == from } == true) {
            save(state.copy(phase = Phase.ROLLED_BACK))
            return
        }
        copies.requestRestore(state.copyId!!, from)
        val problem = docker.composeUp(Rules.MAGNEST)?.let { lastLines(it) } ?: waitFor(from)
        save(
            if (problem == null) {
                state.copy(phase = Phase.ROLLED_BACK)
            } else {
                state.copy(phase = Phase.NOT_BACK, details = state.details + problem)
            },
        )
    }

    /** Null when Magnest runs [version] and is healthy within the time, else what was seen last. */
    private fun waitFor(version: String): List<String>? {
        val deadline = clock.instant().plus(timing.wait)
        var seen: Docker.Container? = null
        while (clock.instant().isBefore(deadline)) {
            seen = docker.container(Rules.MAGNEST)
            if (seen != null && seen.healthy && seen.version == version) return null
            timing.sleep(timing.poll)
        }
        return listOf(
            "Magnest $version did not become healthy within ${timing.wait.toMinutes()} minutes " +
                "(${seen?.let {
                    "${it.status}, ${it.health ?: "no health check"}, version ${it.version}"
                } ?: "no container"})",
        )
    }

    private fun updateSelfIfOlder() {
        val to = state.toVersion
        val older = to != null && Rules.isVersion(ownVersion) && ownVersion != to
        if (older && docker.isOfficial(Rules.updaterImage(to), to)) docker.startSelfUpdate(Rules.updaterImage(to))
    }

    private fun save(next: UpdaterState) =
        lock.withLock {
            val stamped = next.copy(updatedAt = clock.instant())
            store.save(stamped)
            state = stamped
        }

    companion object {
        private val WAIT: Duration = Duration.ofMinutes(5)
        private val POLL: Duration = Duration.ofSeconds(5)
        const val HTTP_ACCEPTED = 202
        const val BAD_REQUEST = 400
        const val CONFLICT = 409
        const val UNPROCESSABLE = 422
        private const val LOG_LINES = 100
    }
}

/** The labels the Release workflow sets; checked for every image before it runs (updater/docs/security.md). */
fun Docker.isOfficial(
    image: String,
    version: String,
): Boolean {
    val labels = imageLabels(image) ?: return false
    return labels[Rules.SOURCE_LABEL] == Rules.SOURCE && labels[Rules.VERSION_LABEL] == version
}

private const val OUTPUT_LINES = 10

private fun lastLines(output: String) = output.lines().filter { it.isNotBlank() }.takeLast(OUTPUT_LINES)
