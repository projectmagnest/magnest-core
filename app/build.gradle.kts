// The runnable Magnest server: wires all contexts, owns application.yml and serves the web app.
// The only module allowed to depend on -impl modules. See app/docs/index.md.
import io.projectmagnest.build.dockerExecutable
import io.projectmagnest.build.dockerSearchPath
import io.projectmagnest.build.libs

plugins {
    id("magnest.spring-app")
}

// The version comes from the release, never from this file (PRD architecture/releases.md): the Release workflow
// passes -Pmagnest.version=0.1.0-alpha.1; every other build is "dev". See docker/docs/releasing.md.
version =
    providers.gradleProperty("magnest.version").getOrElse("dev").also {
        require(it == "dev" || Regex("""\d+\.\d+\.\d+(-alpha\.[1-9]\d*)?""").matches(it)) {
            "magnest.version must be dev or a release version such as 0.1.0 or 0.1.0-alpha.1, not '$it'"
        }
    }

val contexts = listOf("setup", "users", "auth", "content", "canvas", "sharing", "storage", "backup", "updates")

// The web app's production bundle, served from classpath:/static.
val webApp = configurations.dependencyScope("webApp")
val webAppFiles = configurations.resolvable("webAppFiles") { extendsFrom(webApp.get()) }

dependencies {
    webApp.name(project(path = ":web", configuration = "webDist"))
    contexts.forEach { implementation(project(":modules:$it:$it-impl")) }
    implementation(project(":platform:web"))
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.jackson.module.kotlin)
    implementation(libs.kotlin.reflect)

    testImplementation(project(":platform:architecture-rules"))
    testImplementation(libs.spring.boot.starter.test)
    // DatabaseUpdateIntegrationTest runs Flyway itself on test migrations.
    "integrationTestImplementation"(libs.flyway.core)
    // PostgresToolsInContainer runs the copy before an update's PostgreSQL tools in the test database's container.
    "integrationTestImplementation"(project(":modules:backup:backup-impl"))
}

tasks.processResources {
    from(webAppFiles) { into("static") }
}

tasks.bootJar {
    archiveFileName = "magnest.jar"
}

// The integration tests check that the server reports the version it was built with (CORE-REL-2).
tasks.named<Test>("integrationTest") {
    val builtVersion = project.version.toString()
    inputs.property("magnest.version", builtVersion)
    systemProperty("magnest.built-version", builtVersion)
}

// Docker image for local runs and E2E tests: ghcr.io/projectmagnest/magnest:<version> (dev unless -Pmagnest.version is
// given), for this machine's processor only. Published images are built by the Release workflow. See docker/docs.
val imageName = "ghcr.io/projectmagnest/magnest"
val imageBuildArgs =
    listOf("--build-arg", "MAGNEST_VERSION=$version", "-f", "docker/Dockerfile")

tasks.register<Exec>("dockerImage") {
    group = "build"
    description = "Builds the Docker image $imageName:$version from the boot jar."
    dependsOn(tasks.bootJar)
    workingDir = rootDir
    environment("PATH", dockerSearchPath())
    commandLine(listOf(dockerExecutable(), "build") + imageBuildArgs + listOf("-t", "$imageName:$version", "."))
}

// Checks that the image builds for both kinds of processors, as the Release workflow does (needs buildx with QEMU,
// as in Docker Desktop). Keeps the result in the build cache only.
tasks.register<Exec>("dockerImageMultiArch") {
    group = "build"
    description = "Builds the Docker image for linux/amd64 and linux/arm64 without loading or pushing it."
    dependsOn(tasks.bootJar)
    workingDir = rootDir
    environment("PATH", dockerSearchPath())
    commandLine(
        listOf(dockerExecutable(), "buildx", "build", "--platform", "linux/amd64,linux/arm64") + imageBuildArgs + ".",
    )
}

// Files attached to every release (CORE-REL-1): compose.yaml and .env.example with this version filled in, and the
// API description. .env.example is written as default.env.example, the name GitHub gives an asset that starts with a
// dot, so that the release notes and the docs name the file the admin sees. ./gradlew :app:releaseFiles -Pmagnest.version=0.1.0-alpha.1 -> app/build/release/. The Release
// workflow runs it; the placeholder MAGNEST_VERSION=dev must appear exactly once in each file.
tasks.register("releaseFiles") {
    group = "release"
    description = "Writes compose.yaml, default.env.example and magnest-api.yaml for a release into build/release."
    dependsOn(":api-spec:bundleOpenApi")
    val releaseVersion = version.toString()
    val docker = rootProject.layout.projectDirectory.dir("docker")
    val api = rootProject.layout.projectDirectory.file("api-spec/build/openapi/magnest-api.yaml")
    val out = layout.buildDirectory.dir("release")
    inputs.property("version", releaseVersion)
    inputs.files(docker.file("compose.yaml"), docker.file(".env.example"))
    outputs.dir(out)
    doLast {
        require(releaseVersion != "dev") { "Pass the release version: -Pmagnest.version=0.1.0-alpha.1" }
        val target =
            out
                .get()
                .asFile
                .apply { deleteRecursively() }
                .apply { mkdirs() }
        mapOf("compose.yaml" to "compose.yaml", ".env.example" to "default.env.example").forEach { (name, asset) ->
            val text = docker.file(name).asFile.readText()
            val placeholder = "MAGNEST_VERSION=dev"
            require(text.split(placeholder).size == 2) { "docker/$name must contain $placeholder exactly once" }
            target.resolve(asset).writeText(text.replace(placeholder, "MAGNEST_VERSION=$releaseVersion"))
        }
        api.asFile.copyTo(target.resolve("magnest-api.yaml"))
    }
}

// --- Running locally (see app/docs/running-locally.md) ----------------------------------------------
// Profiles for bootRun: ./gradlew :app:bootRun -Pmagnest.profiles=local (or local,local-https).
tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    providers.gradleProperty("magnest.profiles").orNull?.let { systemProperty("spring.profiles.active", it) }
    jvmArgs("--enable-native-access=ALL-UNNAMED") // libvips through Java FFM (storage)
}

val devCompose = listOf(dockerExecutable(), "compose", "-f", "docker/compose.dev.yaml")
// Outside build/: `clean` must not remove the secret key and media files while the database keeps their rows.
val localDir = layout.projectDirectory.dir(".local")
val oldLocalDir = layout.buildDirectory.dir("local") // used before; removed by localReset too

val localReset =
    tasks.register<Exec>("localReset") {
        group = "local"
        description = "Removes the local database and app/.local: the next run is a first start."
        workingDir = rootDir
        commandLine(devCompose + listOf("down", "-v"))
        val dirs = listOf(localDir.asFile, oldLocalDir.get().asFile)
        doLast { dirs.forEach { it.deleteRecursively() } }
    }

tasks.register<Exec>("localDbUp") {
    group = "local"
    description = "Starts PostgreSQL for local runs (docker/compose.dev.yaml, 127.0.0.1:5433)."
    mustRunAfter(localReset)
    workingDir = rootDir
    environment("PATH", dockerSearchPath())
    commandLine(devCompose + listOf("up", "-d", "--wait"))
}

tasks.register<Exec>("localDbDown") {
    group = "local"
    description = "Stops the local PostgreSQL. Its data is kept."
    workingDir = rootDir
    environment("PATH", dockerSearchPath())
    commandLine(devCompose + listOf("down"))
}

tasks.register<Exec>("localTlsCertificate") {
    group = "local"
    description = "Creates a self-signed certificate for https://localhost:8443 (profile local-https)."
    mustRunAfter(localReset)
    val keystore = localDir.file("tls/localhost.p12").asFile
    outputs.file(keystore)
    onlyIf { !keystore.exists() }
    doFirst { keystore.parentFile.mkdirs() }
    // The keytool of the JDK that runs Gradle: an IDE's PATH may not have one.
    val keytool = File(System.getProperty("java.home"), "bin/keytool").absolutePath
    commandLine(
        keytool,
        "-genkeypair",
        "-alias",
        "localhost",
        "-keyalg",
        "RSA",
        "-keysize",
        "2048",
        "-validity",
        "3650",
        "-storetype",
        "PKCS12",
        "-storepass",
        "magnest-local",
        "-dname",
        "CN=localhost",
        "-ext",
        "SAN=dns:localhost,ip:127.0.0.1",
        "-keystore",
        keystore.absolutePath,
    )
}
