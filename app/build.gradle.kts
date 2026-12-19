// The runnable Magnest server: wires all contexts, owns application.yml and serves the web app.
// The only module allowed to depend on -impl modules. See app/docs/index.md.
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
    commandLine("docker", "build", "-f", "docker/Dockerfile", "-t", "projectmagnest/magnest:dev", ".")
}
