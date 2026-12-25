package io.projectmagnest.updater

import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeUnit

/** What the updater asks of Docker. Fakes in the unit tests; [CliDocker] runs `docker` with fixed arguments. */
interface Docker {
    /** Pulls [image]; null when it worked, else what Docker said. */
    fun pull(image: String): String?

    /** The labels of a pulled image, null when it is not there. */
    fun imageLabels(image: String): Map<String, String>?

    /** The image Compose would run for [service] with the `.env` as it is now. */
    fun composeImage(service: String): String?

    /** `docker compose up -d --no-deps --pull never <service>`; null when it worked. */
    fun composeUp(service: String): String?

    /** The running container of [service], or null. */
    fun container(service: String): Container?

    fun logTail(
        service: String,
        lines: Int,
    ): List<String>

    /** Starts the one-off container that recreates the updater with [image] (self-update). */
    fun startSelfUpdate(image: String): String?

    data class Container(
        val id: String,
        /** `running`, `restarting`, `exited` … */
        val status: String,
        /** `starting`, `healthy`, `unhealthy`, or null without a health check. */
        val health: String?,
        val version: String?,
    ) {
        val healthy get() = status == "running" && health == "healthy"
    }
}

/** Where the updater itself runs: its Compose project and the folder with compose.yaml and .env on the host. */
data class Installation(
    val project: String,
    /** The host path of the folder mounted at /install, as the Docker daemon sees it. */
    val hostDir: String,
    /** The same folder inside the updater's container. */
    val dir: Path,
)

/** Runs a program with a fixed list of arguments, never through a shell. */
fun interface ProcessRunner {
    fun run(
        command: List<String>,
        timeout: Duration,
    ): Result

    data class Result(
        val exitCode: Int,
        val output: String,
    ) {
        val ok get() = exitCode == 0
    }

    companion object {
        private const val MAX_OUTPUT = 64 * 1024

        val SYSTEM =
            ProcessRunner { command, timeout ->
                val process = ProcessBuilder(command).redirectErrorStream(true).start()
                process.outputStream.close()
                val output = StringBuilder()
                val reader =
                    Thread.ofVirtual().start {
                        process.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { if (output.length < MAX_OUTPUT) output.appendLine(it) }
                        }
                    }
                if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly()
                    reader.join(Duration.ofSeconds(1))
                    Result(-1, "$output\nStopped after $timeout")
                } else {
                    reader.join(Duration.ofSeconds(1))
                    Result(process.exitValue(), output.toString())
                }
            }
    }
}

class CliDocker(
    private val installation: Installation,
    private val runner: ProcessRunner = ProcessRunner.SYSTEM,
) : Docker {
    private fun docker(
        vararg args: String,
        timeout: Duration = SHORT,
    ) = runner.run(listOf("docker") + args, timeout)

    /**
     * Compose reads compose.yaml and .env inside this container; relative paths in compose.yaml (such as a media
     * folder) are resolved against the host folder, because the Docker daemon creates the mounts there.
     */
    private fun compose(
        vararg args: String,
        timeout: Duration = SHORT,
    ) = docker(
        "compose",
        "--project-name",
        installation.project,
        "--project-directory",
        installation.hostDir,
        "--file",
        installation.dir.resolve("compose.yaml").toString(),
        "--env-file",
        installation.dir.resolve(".env").toString(),
        *args,
        timeout = timeout,
    )

    override fun pull(image: String) =
        docker("pull", "--quiet", image, timeout = PULL).let {
            if (it.ok) null else it.output
        }

    override fun imageLabels(image: String): Map<String, String>? {
        val result = docker("image", "inspect", "--format", "{{json .Config.Labels}}", image)
        if (!result.ok) return null
        return runCatching { Json.parse(result.output.trim()) }
            .getOrNull()
            ?.let { it as? Map<*, *> }
            ?.entries
            ?.associate { it.key.toString() to it.value.toString() }
            ?: emptyMap()
    }

    override fun composeImage(service: String): String? {
        val result = compose("config", "--format", "json")
        if (!result.ok) return null
        return runCatching {
            Json
                .parse(result.output.trim())
                .asObject()["services"]
                .asObject()[service]
                .asObject()
                .string("image")
        }.getOrNull()
    }

    override fun composeUp(service: String) =
        compose(
            "up",
            "--detach",
            "--no-deps",
            "--pull",
            "never",
            service,
            timeout = UP,
        ).let { if (it.ok) null else it.output }

    override fun container(service: String): Docker.Container? {
        val ids = compose("ps", "--all", "--quiet", service)
        val id =
            ids.output
                .lines()
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?.takeIf { ids.ok }
        val inspect = id?.let { docker("container", "inspect", "--format", CONTAINER_FORMAT, it) }
        return if (id == null || inspect?.ok != true) {
            null
        } else {
            val (status, health, version) = fields(inspect.output, CONTAINER_FIELDS)
            Docker.Container(id, status, health.ifEmpty { null }, version.ifEmpty { null })
        }
    }

    override fun logTail(
        service: String,
        lines: Int,
    ): List<String> {
        val id = container(service)?.id ?: return emptyList()
        return docker("logs", "--tail", lines.toString(), id)
            .output
            .lines()
            .filter { it.isNotBlank() }
            .takeLast(lines)
    }

    override fun startSelfUpdate(image: String): String? =
        docker(
            "run",
            "--detach",
            "--rm",
            "--name",
            "${installation.project}-updater-self-update",
            "--network",
            "none",
            "--volume",
            "/var/run/docker.sock:/var/run/docker.sock",
            "--volume",
            "${installation.hostDir}:/install:ro",
            image,
            SelfUpdate.COMMAND,
            installation.project,
            installation.hostDir,
        ).let { if (it.ok) null else it.output }

    companion object {
        private const val CONTAINER_FIELDS = 3
        private const val CONTAINER_FORMAT =
            """{{.State.Status}}|{{if .State.Health}}{{.State.Health.Status}}{{end}}|""" +
                """{{index .Config.Labels "${Rules.VERSION_LABEL}"}}"""
        private const val SELF_FORMAT =
            """{{index .Config.Labels "com.docker.compose.project"}}|""" +
                """{{range .Mounts}}{{if eq .Destination "/install"}}{{.Source}}{{end}}{{end}}"""

        /** The `|`-separated fields of a `docker inspect --format` line, missing ones empty. */
        private fun fields(
            output: String,
            count: Int,
        ): List<String> {
            val parts = output.trim().split("|")
            return List(count) { parts.getOrElse(it) { "" } }
        }

        private val SHORT = Duration.ofSeconds(60)
        private val PULL = Duration.ofMinutes(25)
        private val UP = Duration.ofMinutes(5)

        /**
         * Finds the updater's own project and the host folder mounted at /install from its container (its id is
         * the host name Docker gives it).
         */
        fun installation(
            containerId: String,
            dir: Path,
            runner: ProcessRunner = ProcessRunner.SYSTEM,
        ): Installation? {
            val result =
                runner.run(
                    listOf("docker", "container", "inspect", "--format", SELF_FORMAT, containerId),
                    SHORT,
                )
            if (!result.ok) return null
            val (project, hostDir) = fields(result.output, 2)
            return Installation(project, hostDir, dir).takeIf { Rules.isProject(project) && hostDir.startsWith("/") }
        }
    }
}
