package io.projectmagnest.core.app.command

import io.projectmagnest.core.app.MagnestApplication
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.Banner
import org.springframework.boot.ExitCodeGenerator
import org.springframework.boot.SpringApplication
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.stereotype.Component

/**
 * Runs the server as a one-off command instead of a web server: `magnest-admin <command> ...` in the Docker image
 * starts the jar with `--magnest.command=<command>`. The web server is not started (`server.port=-1`; the beans that
 * serve requests still exist), so nothing listens on a port. Scheduled jobs do not run, and only warnings are logged,
 * so the output is the command's own. See app/docs/admin-command.md.
 */
object AdminCommandLine {
    const val PROPERTY = "magnest.command"

    fun isCommand(args: Array<String>): Boolean = args.any { it.startsWith("--$PROPERTY=") }

    /** Starts the application without a web server, runs the command and returns its exit code. */
    fun run(args: Array<String>): Int = SpringApplication.exit(start(args))

    /** Starts the application without starting its web server; the command has run when this returns. */
    fun start(args: Array<String>): ConfigurableApplicationContext {
        val application =
            SpringApplication(MagnestApplication::class.java).apply {
                setBannerMode(Banner.Mode.OFF)
                setLogStartupInfo(false)
                setDefaultProperties(
                    mapOf("logging.level.root" to "warn"),
                )
            }
        // A command-line argument wins over SERVER_PORT and every other setting.
        return application.run(*args, "--server.port=-1")
    }
}

/** Runs the command named by `magnest.command` once the application has started, and keeps its exit code. */
@Component
@ConditionalOnProperty(AdminCommandLine.PROPERTY)
class AdminCommandRunner(
    private val resetAdmin: ResetAdminCommand,
    private val copyBeforeUpdate: CopyBeforeUpdateCommand,
) : ApplicationRunner,
    ExitCodeGenerator {
    private var exitCode = 0

    /** A command's output is for the admin's terminal, not the log: standard output, on purpose. */
    private val out = System.out

    override fun run(args: ApplicationArguments) {
        exitCode =
            when (val name = args.getOptionValues(AdminCommandLine.PROPERTY)?.singleOrNull()) {
                ResetAdminCommand.NAME -> {
                    resetAdmin.run(commandArguments(args), out)
                }

                CopyBeforeUpdateCommand.NAME -> {
                    copyBeforeUpdate.run(commandArguments(args), out)
                }

                else -> {
                    out.println("Unknown command \"$name\". Commands: $COMMANDS")
                    ResetAdminCommand.WRONG_USAGE
                }
            }
    }

    override fun getExitCode(): Int = exitCode

    private companion object {
        /** go-back is handled by the magnest-admin script itself, without starting the server. */
        val COMMANDS = listOf(ResetAdminCommand.NAME, CopyBeforeUpdateCommand.NAME, "go-back").joinToString(", ")
    }

    /** What the person typed after the command name; Spring settings (`--spring.x=...`, names with a dot) are not. */
    private fun commandArguments(args: ApplicationArguments): List<String> =
        args.sourceArgs.filterNot { it.startsWith("--") && it.substringBefore('=').contains('.') }
}
