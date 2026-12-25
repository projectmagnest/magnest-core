// The updater (CORE-UPD-4 to 6): a small service next to Magnest, the only one with access to Docker. Kotlin with the
// JDK only, no framework, so that what runs with root-like power stays small enough to read. See updater/docs/index.md.
import io.projectmagnest.build.dockerExecutable
import io.projectmagnest.build.dockerSearchPath

plugins {
    id("magnest.kotlin-conventions")
    application
}

// Same rule as :app: the version comes from the release, every other build is "dev".
version =
    providers.gradleProperty("magnest.version").getOrElse("dev").also {
        require(it == "dev" || Regex("""\d+\.\d+\.\d+(-alpha\.[1-9]\d*)?""").matches(it)) {
            "magnest.version must be dev or a release version such as 0.1.0 or 0.1.0-alpha.1, not '$it'"
        }
    }

// The only place images come from. Built in, never configurable at run time: test images for the compose scenario
// tests are built with -Pmagnest.image-repository=localhost:5000/projectmagnest (scripts/update-test).
val imageRepository = providers.gradleProperty("magnest.image-repository").getOrElse("ghcr.io/projectmagnest")

application {
    mainClass = "io.projectmagnest.updater.MainKt"
    applicationName = "magnest-updater"
}

val generatedBuildInfo = layout.buildDirectory.dir("generated/build-info/kotlin")
val buildInfo =
    tasks.register("buildInfo") {
        val updaterVersion = version.toString()
        val repository = imageRepository
        val out = generatedBuildInfo
        inputs.property("version", updaterVersion)
        inputs.property("repository", repository)
        outputs.dir(out)
        doLast {
            val file = out.get().file("io/projectmagnest/updater/BuildInfo.kt").asFile
            file.parentFile.mkdirs()
            file.writeText(
                """
                |package io.projectmagnest.updater
                |
                |/** Written by the build (updater/build.gradle.kts). */
                |object BuildInfo {
                |    const val VERSION = "$updaterVersion"
                |    const val IMAGE_REPOSITORY = "$repository"
                |}
                |
                """.trimMargin(),
            )
        }
    }
kotlin.sourceSets["main"].kotlin.srcDir(buildInfo)

tasks.jar {
    archiveFileName = "magnest-updater.jar"
    manifest { attributes("Main-Class" to "io.projectmagnest.updater.MainKt") }
}

kover {
    reports {
        verify {
            rule("Updater line coverage") { minBound(80) }
        }
    }
}
tasks.named("check") { dependsOn("koverVerify") }

// Image for this machine: <repository>/magnest-updater:<version>. Published images come from the Release workflow.
val imageName = "$imageRepository/magnest-updater"
tasks.register<Exec>("dockerImage") {
    group = "build"
    description = "Builds the Docker image $imageName:$version."
    dependsOn(tasks.installDist)
    workingDir = rootDir
    environment("PATH", dockerSearchPath())
    commandLine(
        dockerExecutable(),
        "build",
        "--build-arg",
        "MAGNEST_VERSION=$version",
        "-f",
        "docker/updater.Dockerfile",
        "-t",
        "$imageName:$version",
        ".",
    )
}
