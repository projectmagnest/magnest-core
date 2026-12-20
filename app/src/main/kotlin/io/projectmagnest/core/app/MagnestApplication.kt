package io.projectmagnest.core.app

import io.projectmagnest.core.app.command.AdminCommandLine
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import kotlin.system.exitProcess

/** The Magnest server. Scans every context under io.projectmagnest.core. */
@SpringBootApplication(scanBasePackages = ["io.projectmagnest.core"])
class MagnestApplication

fun main(args: Array<String>) {
    if (AdminCommandLine.isCommand(args)) exitProcess(AdminCommandLine.run(args))
    runApplication<MagnestApplication>(*args)
}
