package io.projectmagnest.build

import java.io.File

/**
 * The `docker` command as an absolute path. An IDE started from the macOS Dock gives Gradle a minimal PATH without
 * `/usr/local/bin` or `/opt/homebrew/bin`, so a plain `docker` fails there with "A problem occurred starting
 * process 'command 'docker''". Looks on the PATH first, then where Docker Desktop, Homebrew, OrbStack and Rancher
 * Desktop install it; falls back to plain `docker`.
 */
fun dockerExecutable(): String {
    val home = System.getProperty("user.home")
    val onPath = System.getenv("PATH").orEmpty().split(File.pathSeparator).filter(String::isNotBlank)
    val wellKnown =
        listOf(
            "/usr/local/bin",
            "/opt/homebrew/bin",
            "/Applications/Docker.app/Contents/Resources/bin",
            "$home/.docker/bin",
            "$home/.orbstack/bin",
            "$home/.rd/bin",
        )
    return (onPath + wellKnown)
        .map { File(it, "docker") }
        .firstOrNull { it.isFile && it.canExecute() }
        ?.absolutePath
        ?: "docker"
}

/**
 * PATH for processes that run `docker`: the folder of [dockerExecutable] first, because `docker compose` calls
 * helpers from it (credential helpers such as `docker-credential-desktop`).
 */
fun dockerSearchPath(): String {
    val dockerDir = File(dockerExecutable()).parent
    val path = System.getenv("PATH").orEmpty()
    return listOfNotNull(dockerDir, path.ifBlank { null }).joinToString(File.pathSeparator)
}
