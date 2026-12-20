// The runnable Magnest server: wires all contexts, owns application.yml and serves the web app.
// The only module allowed to depend on -impl modules. See app/docs/index.md.
import io.projectmagnest.build.dockerExecutable
import io.projectmagnest.build.dockerSearchPath
import io.projectmagnest.build.libs

plugins {
    id("magnest.spring-app")
}

version = "0.1.0-SNAPSHOT"

val contexts = listOf("setup", "users", "auth", "content", "canvas", "sharing", "storage")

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
}

tasks.processResources {
    from(webAppFiles) { into("static") }
}

tasks.bootJar {
    archiveFileName = "magnest.jar"
}

// Docker image for local runs and E2E tests: projectmagnest/magnest:dev. See docker/README.md.
tasks.register<Exec>("dockerImage") {
    group = "build"
    description = "Builds the Docker image projectmagnest/magnest:dev from the boot jar."
    dependsOn(tasks.bootJar)
    workingDir = rootDir
    environment("PATH", dockerSearchPath())
    commandLine(dockerExecutable(), "build", "-f", "docker/Dockerfile", "-t", "projectmagnest/magnest:dev", ".")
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
