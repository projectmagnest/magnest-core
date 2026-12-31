// The web app (React + TypeScript). Gradle downloads Node and pnpm, so nothing has to be installed by hand.
// check: lint + typecheck + Vitest. assemble: production bundle in dist/, packaged into :app as static files.
// e2eTest: Playwright against the real server in Docker (not part of check). See web/docs/index.md.
import com.github.gradle.node.pnpm.task.PnpmTask
import io.projectmagnest.build.dockerExecutable
import io.projectmagnest.build.dockerSearchPath

plugins {
    base
    alias(libs.plugins.node.gradle)
}

node {
    download = true
    version = "26.15.1"
    pnpmVersion = "12.30.1"
    distBaseUrl = null // the Node.js repository is declared in settings.gradle.kts
}

val sources =
    fileTree(projectDir) {
        include("src/**", "public/**", "e2e/**", "scripts/**", "*.json", "*.ts", "*.js", "index.html", ".prettierrc.json")
        exclude("src/shared/api/generated/**", "src/design/generated/**")
    }
val openApiSources = rootProject.layout.projectDirectory.dir("api-spec/src/main/openapi")

fun registerPnpm(
    name: String,
    script: List<String>,
    configure: PnpmTask.() -> Unit = {},
) = tasks.register<PnpmTask>(name) {
    dependsOn(tasks.named("pnpmInstall"))
    args = script
    inputs.files(sources).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(openApiSources).withPathSensitivity(PathSensitivity.RELATIVE)
    configure()
}

/** A verification task without real outputs: a marker file makes it up to date until its inputs change. */
fun registerPnpmCheck(
    name: String,
    script: List<String>,
    configure: PnpmTask.() -> Unit = {},
) = registerPnpm(name, script) {
    group = "verification"
    val marker = layout.buildDirectory.file("verification/$name.ok")
    outputs.file(marker)
    doLast { marker.get().asFile.writeText("ok") }
    configure()
}

val webTypecheck =
    registerPnpmCheck("webTypecheck", listOf("run", "typecheck")) {
        description = "TypeScript type check (strict)."
    }
val webLint =
    registerPnpmCheck("webLint", listOf("run", "lint")) {
        description = "ESLint + Prettier check."
        dependsOn(webTypecheck) // ESLint's type-aware rules need the generated API types.
    }
val webTest =
    registerPnpmCheck("webTest", listOf("run", "test")) {
        description = "Vitest unit and component tests."
    }
val webBuild =
    registerPnpm("webBuild", listOf("run", "build")) {
        group = "build"
        description = "Production bundle in web/dist."
        outputs.dir(layout.projectDirectory.dir("dist"))
    }

tasks.named("check") { dependsOn(webLint, webTypecheck, webTest) }

// Development server on http://localhost:5173 with hot reload; /api goes to the local server.
// ./gradlew :web:dev (server on http://localhost:8080) or -Pmagnest.server=https://localhost:8443 (public, HTTPS).
registerPnpm("dev", listOf("run", "dev")) {
    group = "local"
    description = "Vite development server on http://localhost:5173 (see app/docs/running-locally.md)."
    environment.put("MAGNEST_SERVER", providers.gradleProperty("magnest.server").orElse("http://localhost:8080"))
    outputs.upToDateWhen { false }
}
tasks.named("assemble") { dependsOn(webBuild) }
tasks.named<Delete>("clean") { delete("dist") }

// The bundle, for :app to package as static resources.
val webDist = configurations.consumable("webDist")
artifacts { add(webDist.name, layout.projectDirectory.dir("dist")) { builtBy(webBuild) } }

// --- End-to-end tests ----------------------------------------------------------------------------
val compose =
    listOf(
        dockerExecutable(),
        "compose",
        "-p",
        "magnest-e2e",
        "-f",
        "../docker/compose.yaml",
        "-f",
        "../docker/compose.e2e.yaml",
    )

val e2eEnvironment =
    mapOf(
        // The image :app:dockerImage builds: ghcr.io/projectmagnest/magnest:<version>.
        "MAGNEST_VERSION" to providers.gradleProperty("magnest.version").getOrElse("dev"),
        "MAGNEST_INSTALLATION_TYPE" to "home",
        "MAGNEST_PORT" to "18080",
    )
val e2eUp = tasks.register<Exec>("e2eUp") {
    group = "verification"
    description = "Starts Magnest + PostgreSQL in Docker for the E2E tests (port 18080)."
    dependsOn(":app:dockerImage")
    environment(e2eEnvironment)
    environment("PATH", dockerSearchPath())
    commandLine(compose + listOf("up", "-d", "--wait", "--force-recreate", "--renew-anon-volumes"))
}
val e2eDown = tasks.register<Exec>("e2eDown") {
    group = "verification"
    description = "Stops the E2E environment and removes its data."
    environment(e2eEnvironment)
    environment("PATH", dockerSearchPath())
    commandLine(compose + listOf("down", "-v"))
}
// On a fresh Linux machine (CI) the browser also needs system libraries: -Pplaywright.with-deps=true.
val playwrightWithDeps = providers.gradleProperty("playwright.with-deps").map { it.toBoolean() }.getOrElse(false)
val playwrightInstall =
    registerPnpm(
        "playwrightInstall",
        listOf("exec", "playwright", "install") + (if (playwrightWithDeps) listOf("--with-deps") else emptyList()) +
            "chromium",
    ) {
        outputs.upToDateWhen { false }
    }
registerPnpm("e2eTest", listOf("exec", "playwright", "test")) {
    group = "verification"
    description = "Playwright E2E tests against the real server in Docker."
    dependsOn(e2eUp, playwrightInstall)
    // Lets the first-start test recreate the server container with the same settings (CORE-START-1).
    environment.putAll(
        e2eEnvironment + ("MAGNEST_E2E_COMPOSE" to compose.joinToString(" ")) + ("PATH" to dockerSearchPath()),
    )
    finalizedBy(e2eDown)
    outputs.upToDateWhen { false }
}
