package io.projectmagnest.updater

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.Base64
import java.util.concurrent.TimeUnit

/** `.env` files and the version in them; null when Compose refuses the file. */
object EnvLines {
    private const val TAB = "\t"

    private val VALUES: List<Pair<String, String?>> =
        listOf(
            OLD to OLD,
            "$OLD   # installed on 23 December" to OLD,
            "$OLD #c" to OLD,
            """$OLD # it's "new"""" to OLD,
            "$OLD$TAB # c" to OLD,
            "$OLD$TAB# c" to "$OLD$TAB# c",
            "$OLD $TAB# c" to "$OLD $TAB# c",
            "$OLD#c" to "$OLD#c",
            "  $OLD  " to OLD,
            """"$OLD"""" to OLD,
            """"$OLD" # c""" to OLD,
            """"$OLD"$TAB# c""" to OLD,
            """"$OLD"# c""" to OLD,
            """  "$OLD" # c""" to OLD,
            "'$OLD'" to OLD,
            "'$OLD' # it's new" to OLD,
            "'$OLD'$TAB# c" to OLD,
            """"$OLD # c"""" to "$OLD # c",
            """" $OLD """" to " $OLD ",
            """$OLD"""" to """$OLD"""",
            """"$OLD""" to null,
            "'$OLD" to null,
            "" to "",
            " # c" to "# c",
            "$OLD # c\r" to OLD,
            """"$OLD" # c""" + "\r" to OLD,
        )

    val ALL: List<Pair<String, String?>> =
        VALUES.map { (value, version) -> "MAGNEST_VERSION=$value\n" to version } +
            listOf(
                "  MAGNEST_VERSION=$OLD # c\n" to OLD,
                "MAGNEST_VERSION=$NEW\nMAGNEST_VERSION=$OLD # c\n" to OLD,
                "MAGNEST_VERSION=$OLD # c\n#MAGNEST_VERSION=$NEW\n" to OLD,
            )
}

/**
 * Compose itself reads [EnvLines] as the updater does (`EnvFileTest` checks the same list). Runs in the official Docker
 * CLI image, because not every machine that runs the tests has the Compose plugin; it needs no access to Docker.
 */
class ComposeEnvTest {
    @Test
    fun `docker compose config reads the same version`() {
        val answers = compose(EnvLines.ALL.map { it.first })

        answers shouldHaveSize EnvLines.ALL.size
        EnvLines.ALL.zip(answers).forEach { (case, answer) -> withClue(case.first) { answer shouldBe case.second } }
    }

    /** What Compose puts in for the version, for every `.env`; null when it refuses the file. */
    private fun compose(envFiles: List<String>): List<String?> {
        val process =
            ProcessBuilder("docker", "run", "--rm", "--interactive", "--network", "none", IMAGE, "sh", "-c", SCRIPT)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start()
        process.outputStream.bufferedWriter().use { input ->
            envFiles.forEach { input.write(Base64.getEncoder().encodeToString(it.toByteArray()) + "\n") }
        }
        val lines = process.inputStream.bufferedReader().readLines()
        process.waitFor(1, TimeUnit.MINUTES) shouldBe true
        process.exitValue() shouldBe 0
        return lines.map { if (it == REFUSED) null else version(it) }
    }

    private fun version(config: String): String =
        listOf("services", "test", "environment")
            .fold(Json.parse(config).asObject()) { json, name -> json[name].asObject() }["VERSION"] as String

    private companion object {
        /** Compose 5.8.1. */
        const val IMAGE = "docker:29.10.2-cli@sha256:cc8dfc3346c62e18fef4a763004e6a4a09edbe23c2796b5a531bc416fea27439"
        const val REFUSED = "refused"

        /** One `.env` per line of input (Base64); for each, one line of JSON (the configuration) or [REFUSED]. */
        val SCRIPT =
            """
            mkdir /test && cd /test
            echo 'services: {test: {image: test, environment: {VERSION: "${'$'}{MAGNEST_VERSION}"}}}' > compose.yaml
            docker compose version >&2 || exit 1
            while read -r line; do
              echo "${'$'}line" | base64 -d > .env
              if docker compose config --format json > config.json 2> error; then
                tr -d '\n' < config.json; echo
              elif grep -q 'unterminated quoted value' error; then
                echo $REFUSED
              else
                cat error >&2; exit 1
              fi
            done
            """.trimIndent()
    }
}
