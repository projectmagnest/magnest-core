package io.projectmagnest.updater

import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * Starts the updater (updater/docs/index.md), or, with `self-update`, the one-off container that replaces it.
 * The folders are fixed by its image and compose.yaml; nothing comes from Magnest.
 */
fun main(args: Array<String>) {
    if (args.firstOrNull() == SelfUpdate.COMMAND) exitProcess(SelfUpdate.run(args.drop(1)))
    val install = Path.of(System.getenv("MAGNEST_UPDATER_INSTALL_DIR") ?: "/install")
    val installation =
        CliDocker.installation(System.getenv("HOSTNAME").orEmpty(), install)
            ?: fail("Cannot find this container's Compose project and the folder mounted at /install; see updater/docs")
    val engine =
        Engine(
            StateStore(Path.of("/var/lib/magnest-updater/state")),
            EnvFile(install.resolve(".env")),
            CliDocker(installation),
            Copies(Path.of("/var/lib/magnest/backups")),
        )
    val key = KeyFile.readOrCreate(Path.of("/var/lib/magnest-updater/key"))
    engine.resume()
    Api(engine, key).start(PORT)
    println(
        "Magnest updater ${BuildInfo.VERSION} for project ${installation.project} in ${installation.hostDir}, " +
            "images from ${BuildInfo.IMAGE_REPOSITORY}",
    )
}

private const val PORT = 8081

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(1)
}
