package io.projectmagnest.updater

import java.nio.file.Path
import java.time.Duration

/**
 * The updater cannot replace its own container from inside it: Compose would stop it halfway. After a successful
 * update it starts the *new* updater image once as a separate container, which runs this, recreates the service
 * `updater` and removes itself (`--rm`).
 */
object SelfUpdate {
    const val COMMAND = "self-update"

    fun run(
        args: List<String>,
        runner: ProcessRunner = ProcessRunner.SYSTEM,
        pause: Duration = Duration.ofSeconds(2),
    ): Int {
        val project = args.getOrNull(0)
        val hostDir = args.getOrNull(1)
        val valid = args.size == 2 && Rules.isProject(project) && hostDir?.startsWith("/") == true
        if (!valid) {
            System.err.println("Usage: self-update <compose project> <host folder>")
            return 2
        }
        // The old updater answers Magnest's request first.
        Thread.sleep(pause)
        val result = CliDocker(Installation(project!!, hostDir, Path.of("/install")), runner).composeUp(Rules.UPDATER)
        if (result != null) System.err.println(result)
        return if (result == null) 0 else 1
    }
}
