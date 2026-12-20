// Base for every Kotlin module: JDK 25 toolchain, Spring Boot BOM, formatting, static analysis,
// unit tests (JUnit 5 + Kotest assertions + MockK) and coverage. See build-logic/docs/index.md.
import dev.detekt.gradle.Detekt
import io.projectmagnest.build.ArchUnitClassesArgument
import io.projectmagnest.build.libs
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("com.diffplug.spotless")
    id("dev.detekt")
    id("org.jetbrains.kotlinx.kover")
}

group = "io.projectmagnest.core"
version = rootProject.version

java {
    toolchain { languageVersion = JavaLanguageVersion.of(25) }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_25
        allWarningsAsErrors = true
        freeCompilerArgs.addAll("-Xjsr305=strict")
    }
}

dependencies {
    "implementation"(platform(libs.spring.boot.dependencies))
    "testImplementation"(platform(libs.testcontainers.bom))
    "testImplementation"("org.junit.jupiter:junit-jupiter")
    "testImplementation"(libs.kotest.assertions.core)
    "testImplementation"(libs.mockk)
    "testRuntimeOnly"(libs.junit.platform.launcher)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // `--tests '*ArchitectureTest'` across all modules must not fail in modules without such a test.
    filter.isFailOnNoMatchingTests = false
    jvmArgs("-XX:+EnableDynamicAgentLoading") // MockK / ByteBuddy agent
    jvmArgs("--enable-native-access=ALL-UNNAMED") // libvips through Java FFM (storage, CORE-IMG)
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// Architecture tests (platform/architecture-rules) analyse exactly this module's production classes.
val mainClassesDirs = sourceSets["main"].output.classesDirs
tasks.named<Test>("test") {
    jvmArgumentProviders.add(ArchUnitClassesArgument(mainClassesDirs))
}

spotless {
    kotlin {
        target("src/**/*.kt")
        ktlint(libs.versions.ktlint.get())
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktlint(libs.versions.ktlint.get())
    }
}

detekt {
    buildUponDefaultConfig = true
    parallel = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

tasks.withType<Detekt>().configureEach {
    // Generated jOOQ and OpenAPI code is not ours to lint.
    exclude { it.file.path.contains("${File.separator}generated${File.separator}") }
    jvmTarget = "25"
}
