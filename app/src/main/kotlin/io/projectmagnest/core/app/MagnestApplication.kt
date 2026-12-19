package io.projectmagnest.core.app

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

/** The Magnest server. Scans every context under io.projectmagnest.core. */
@SpringBootApplication(scanBasePackages = ["io.projectmagnest.core"])
class MagnestApplication

fun main(args: Array<String>) {
    runApplication<MagnestApplication>(*args)
}
