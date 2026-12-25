package io.projectmagnest.updater

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainInOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

class RulesTest {
    @Test
    fun `release versions in order, an alpha before its version`() {
        listOf("0.1.0-alpha.1", "0.1.0-alpha.2", "0.1.0-alpha.10", "0.1.0", "0.1.1", "0.10.0", "1.0.0")
            .zipWithNext()
            .forEach { (older, newer) -> Rules.isNewer(newer, older) shouldBe true }
        Rules.isNewer(OLD, OLD) shouldBe false
        listOf("dev", "latest", "v0.1.0", "0.1", "0.1.0-alpha.0", "0.1.0-beta.1", "01.0.0", "0.1.0\n").forEach {
            Rules.isVersion(it) shouldBe false
        }
    }

    @Test
    fun `copy ids, run ids and project names`() {
        Rules.isCopyId(COPY) shouldBe true
        listOf("../x", "20261225T120000Z_../../etc", "20261225T120000Z_0.1.0/..", "").forEach {
            Rules.isCopyId(it) shouldBe
                false
        }
        Rules.isRunId(RUN) shouldBe true
        Rules.isRunId(RUN.uppercase()) shouldBe false
        Rules.isProject("magnest") shouldBe true
        Rules.isProject("../magnest") shouldBe false
    }

    @Test
    fun `images come only from the repository built in`() {
        Rules.magnestImage(NEW) shouldBe "${BuildInfo.IMAGE_REPOSITORY}/magnest:$NEW"
        Rules.updaterImage(NEW) shouldBe "${BuildInfo.IMAGE_REPOSITORY}/magnest-updater:$NEW"
    }
}

class JsonTest {
    @Test
    fun `reads and writes what the updater needs`() {
        val text = """{"a":"x\"y\\z\n\u00e9","b":[1,-2.5e3,true,false,null],"c":{}}"""
        val value = Json.parse(text)

        value shouldBe
            mapOf(
                "a" to """x"y\z""" + "\né",
                "b" to listOf("1", "-2.5e3", true, false, null),
                "c" to emptyMap<String, Any?>(),
            )
        Json.parse(Json.write(value)) shouldBe value
        Json.write(mapOf("t" to "\t\u0001")) shouldBe """{"t":"\t\u0001"}"""
    }

    @Test
    fun `refuses what is not JSON`() {
        listOf(
            "",
            "{",
            """{"a":1,"a":2}""",
            "[1,]",
            "{\"a\":1} x",
            "'a'",
            """{"a":"""" + "\u0001" + """"}""",
            "[".repeat(40) + "]".repeat(40),
            """"\x"""",
        ).forEach { shouldThrow<JsonException> { Json.parse(it) } }
        shouldThrow<JsonException> { Json.parse("[]").asObject() }
    }
}

class EnvFileTest {
    private val file: Path = Files.createTempDirectory("env").resolve(".env")

    @Test
    fun `changes only the version line and keeps the rest`() {
        Files.write(file, listOf("# Magnest", "MAGNEST_VERSION=$OLD", "MAGNEST_DB_PASSWORD=secret"))
        val env = EnvFile(file)

        env.setVersion(NEW)

        Files.readAllLines(file) shouldBe listOf("# Magnest", "MAGNEST_VERSION=$NEW", "MAGNEST_DB_PASSWORD=secret")
        env.version() shouldBe NEW
    }

    @Test
    fun `reads quoted versions, adds a missing line and keeps the file's permissions`() {
        Files.writeString(file, """MAGNEST_VERSION="$OLD"""")
        Files.setPosixFilePermissions(
            file,
            java.nio.file.attribute.PosixFilePermissions
                .fromString("rw-------"),
        )
        EnvFile(file).version() shouldBe OLD

        Files.writeString(file, "OTHER=1")
        EnvFile(file).setVersion(NEW)

        Files.readString(file) shouldBe "OTHER=1\nMAGNEST_VERSION=$NEW\n"
        java.nio.file.attribute.PosixFilePermissions
            .toString(Files.getPosixFilePermissions(file)) shouldBe "rw-------"
        shouldThrow<IllegalArgumentException> { EnvFile(file).setVersion("latest\nEVIL=1") }
    }

    @Test
    fun `reads the value as Compose does`() {
        EnvLines.ALL.forEach { (text, value) ->
            Files.writeString(file, text)

            withClue(text) { EnvFile(file).version() shouldBe value }
        }
    }

    @Test
    fun `what is not exactly a release version stays refused`() {
        listOf("$OLD#c", "$OLD\t# c", "dev # c", "\"latest\" # c", "\"$OLD # c\"", "\"$OLD", " # c", "").forEach {
            Files.writeString(file, "MAGNEST_VERSION=$it\n")

            withClue(it) { Rules.isVersion(EnvFile(file).version()) shouldBe false }
        }
    }

    @Test
    fun `changes only the value, and back again`() {
        listOf(
            listOf("MAGNEST_VERSION=%s   # installed on 23 December", "OTHER=1 # one", "").joinToString("\n"),
            "MAGNEST_VERSION=%s\t # c\n",
            """MAGNEST_VERSION="%s" # "c"""" + "\n",
            "MAGNEST_VERSION='%s' # it's new",
            listOf("  MAGNEST_VERSION=  %s  ", "", "# end", "", "").joinToString("\n"),
            listOf("# Windows", "MAGNEST_VERSION=%s # c", "OTHER=1", "").joinToString("\r\n"),
            listOf("MAGNEST_VERSION=0.1.0-alpha.1 # not used", "MAGNEST_VERSION=%s # used", "").joinToString("\n"),
        ).forEach { line ->
            withClue(line) {
                Files.writeString(file, line.format(OLD))
                val env = EnvFile(file)

                listOf(NEW, OLD).forEach {
                    env.setVersion(it)
                    Files.readString(file) shouldBe line.format(it)
                    env.version() shouldBe it
                }
            }
        }
    }

    @Test
    fun `a value that is not a version is replaced completely`() {
        listOf("", "\"$OLD", "$OLD\t# c").forEach {
            Files.writeString(file, "MAGNEST_VERSION=$it\nOTHER=1\n")

            EnvFile(file).setVersion(NEW)

            Files.readString(file) shouldBe "MAGNEST_VERSION=$NEW\nOTHER=1\n"
        }
    }
}

class CopiesTest {
    private val installation = TestInstallation()

    @Test
    fun `a complete copy of the running version is fine`() {
        installation.copies.problem(COPY, OLD) shouldBe null
    }

    @Test
    fun `a copy that is missing, of another version, incomplete or changed is refused`() {
        installation.copies.problem("20261225T130000Z_0.1.0-alpha.2", OLD) shouldContain "no copy"
        installation.copies.problem(COPY, NEW) shouldContain "not $NEW"
        installation.writeCopy("20261225T150000Z_0.1.0-alpha.2", OLD, manifestId = COPY)
        installation.copies.problem("20261225T150000Z_0.1.0-alpha.2", OLD) shouldContain "another copy"

        val dir = installation.backups.resolve("before-update/$COPY")
        Files.writeString(dir.resolve("database.dump"), "content of database.dumX")
        installation.copies.problem(COPY, OLD) shouldContain "changed"
        Files.writeString(dir.resolve("database.dump"), "short")
        installation.copies.problem(COPY, OLD) shouldContain "another size"
        Files.delete(dir.resolve("database.dump"))
        installation.copies.problem(COPY, OLD) shouldContain "missing"
        Files.writeString(dir.resolve("manifest.json"), "{")
        installation.copies.problem(COPY, OLD) shouldContain "cannot be read"
        Files.writeString(dir.resolve("manifest.json"), """{"id":"$COPY","version":"$OLD","files":[]}""")
        installation.copies.problem(COPY, OLD) shouldContain "does not list"
    }

    @Test
    fun `the restore request names the copy and the version`() {
        installation.copies.requestRestore(COPY, OLD)

        installation.restoreRequest() shouldBe """{"copyId":"$COPY","version":"$OLD"}"""
    }
}

/** The commands the updater gives Docker: fixed arguments, never a shell, only its own project and services. */
class CliDockerTest {
    private val commands = mutableListOf<List<String>>()
    private var answer: (List<String>) -> ProcessRunner.Result = { ProcessRunner.Result(0, "") }
    private val runner =
        ProcessRunner { command, _ ->
            commands += command
            answer(command)
        }
    private val installation = Installation("magnest", "/home/admin/magnest", Path.of("/install"))
    private val docker = CliDocker(installation, runner)

    @Test
    fun `compose runs on the admin's files with the host folder as project directory`() {
        docker.composeUp(Rules.MAGNEST) shouldBe null

        commands.single() shouldBe
            listOf(
                "docker",
                "compose",
                "--project-name",
                "magnest",
                "--project-directory",
                "/home/admin/magnest",
                "--file",
                "/install/compose.yaml",
                "--env-file",
                "/install/.env",
                "up",
                "--detach",
                "--no-deps",
                "--pull",
                "never",
                "magnest",
            )
    }

    @Test
    fun `reads images, containers and logs`() {
        answer = { command ->
            when {
                "image" in command -> {
                    ProcessRunner.Result(
                        0,
                        """{"${Rules.SOURCE_LABEL}":"${Rules.SOURCE}","${Rules.VERSION_LABEL}":"$NEW"}""",
                    )
                }

                "config" in command -> {
                    ProcessRunner.Result(
                        0,
                        """{"services":{"magnest":{"image":"${Rules.magnestImage(OLD)}"}}}""",
                    )
                }

                "ps" in command -> {
                    ProcessRunner.Result(0, "abc123\n")
                }

                "container" in command -> {
                    ProcessRunner.Result(0, "running|healthy|$OLD\n")
                }

                "logs" in command -> {
                    ProcessRunner.Result(0, listOf("line 1", "", "line 2", "").joinToString("\n"))
                }

                else -> {
                    ProcessRunner.Result(1, "unexpected")
                }
            }
        }

        docker.imageLabels(Rules.magnestImage(NEW)) shouldBe
            mapOf(Rules.SOURCE_LABEL to Rules.SOURCE, Rules.VERSION_LABEL to NEW)
        docker.composeImage(Rules.MAGNEST) shouldBe Rules.magnestImage(OLD)
        docker.container(Rules.MAGNEST) shouldBe Docker.Container("abc123", "running", "healthy", OLD)
        docker.logTail(Rules.MAGNEST, 100) shouldBe listOf("line 1", "line 2")
        commands.flatten().none { it == "sh" || it == "-c" } shouldBe true
    }

    @Test
    fun `failures come back as Docker's words`() {
        answer = { ProcessRunner.Result(1, "Error response from daemon: manifest unknown") }

        docker.pull(Rules.magnestImage(NEW)) shouldContain "manifest unknown"
        docker.imageLabels(Rules.magnestImage(NEW)) shouldBe null
        docker.composeImage(Rules.MAGNEST) shouldBe null
        docker.container(Rules.MAGNEST) shouldBe null
        docker.logTail(Rules.MAGNEST, 10) shouldBe emptyList()
    }

    @Test
    fun `the self-update container gets the socket and the admin's folder read-only, no network`() {
        docker.startSelfUpdate(Rules.updaterImage(NEW)) shouldBe null

        commands.single() shouldContainInOrder
            listOf(
                "run",
                "--detach",
                "--rm",
                "--network",
                "none",
                "/home/admin/magnest:/install:ro",
                Rules.updaterImage(NEW),
                "self-update",
                "magnest",
                "/home/admin/magnest",
            )
    }

    @Test
    fun `finds its own project and host folder`() {
        answer = { ProcessRunner.Result(0, "magnest|/home/admin/magnest\n") }
        CliDocker.installation("abc", Path.of("/install"), runner) shouldBe installation

        answer = { ProcessRunner.Result(0, "magnest|\n") }
        CliDocker.installation("abc", Path.of("/install"), runner) shouldBe null
    }

    @Test
    fun `self-update recreates only the updater`() {
        SelfUpdate.run(listOf("magnest", "/home/admin/magnest"), runner, Duration.ZERO) shouldBe 0
        commands.single().takeLast(5) shouldBe
            listOf("up", "--detach", "--no-deps", "--pull", "never").let { it.drop(1) + "updater" }
        SelfUpdate.run(listOf("../x", "/home"), runner, Duration.ZERO) shouldBe 2
        SelfUpdate.run(listOf("magnest", "relative"), runner, Duration.ZERO) shouldBe 2
    }

    @Test
    fun `the system runner runs a program and stops it after the time`() {
        ProcessRunner.SYSTEM.run(listOf("echo", "hello"), Duration.ofSeconds(10)).let {
            it.ok shouldBe true
            it.output.trim() shouldBe "hello"
        }
        ProcessRunner.SYSTEM.run(listOf("sleep", "5"), Duration.ofMillis(100)).exitCode shouldBe -1
    }
}
