// The HTTP API contract (API-first). Generates, per context, Kotlin Spring interfaces + DTOs into
// io.projectmagnest.core.openapi.<context>, bundles the published description and checks compatibility.
// See api-spec/docs/index.md.
import io.projectmagnest.build.OpenApiCompatibilityTask
import io.projectmagnest.build.libs
import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    id("magnest.kotlin-conventions")
    `java-library`
    alias(libs.plugins.openapi.generator)
}

val specDir = layout.projectDirectory.dir("src/main/openapi")
val rootSpec = specDir.file("magnest-api.yaml")
val templatesDir = layout.projectDirectory.dir("src/main/openapi-templates/kotlin-spring")
val generatedSources = layout.buildDirectory.dir("generated/openapi")

/** Contexts that own a part of the API: one folder with <context>.yaml each. */
val apiContexts =
    specDir.asFile
        .listFiles { file -> file.isDirectory && file.name != "common" }
        .orEmpty()
        .map { it.name }
        .sorted()

val generateApiTasks =
    apiContexts.map { context ->
        tasks.register<GenerateTask>("generateOpenApi${context.replaceFirstChar(Char::uppercase)}") {
            group = "openapi"
            description = "Generates Kotlin Spring interfaces and DTOs for the '$context' part of the API."
            generatorName = "kotlin-spring"
            inputSpec = specDir.file("$context/$context.yaml")
            inputs.dir(specDir)
            outputDir = generatedSources.map { it.dir(context) }
            packageName = "io.projectmagnest.core.openapi.$context"
            apiPackage = "io.projectmagnest.core.openapi.$context.api"
            modelPackage = "io.projectmagnest.core.openapi.$context.model"
            generateApiTests = false
            generateModelTests = false
            generateApiDocumentation = false
            generateModelDocumentation = false
            cleanupOutput = true
            configOptions =
                mapOf(
                    "useSpringBoot4" to "true",
                    "useJackson3" to "true",
                    "interfaceOnly" to "true",
                    "skipDefaultInterface" to "true",
                    "useTags" to "true",
                    "requestMappingMode" to "none",
                    "useBeanValidation" to "true",
                    "useResponseEntity" to "true",
                    "documentationProvider" to "none",
                    "annotationLibrary" to "none",
                    "enumPropertyNaming" to "UPPERCASE",
                    "generateJsonIncludeAnnotations" to "false",
                    "sourceFolder" to "src/main/kotlin",
                )
            // One template override (api-spec/src/main/openapi-templates): a binary request body (image upload)
            // becomes an InputStreamResource, which Spring hands over unread, instead of MultipartFile, which
            // cannot read a raw body.
            templateDir = templatesDir
            globalProperties = mapOf("apis" to "", "models" to "", "supportingFiles" to "false")
        }
    }

// Constant with info.version of the root description, used by the server-info endpoint.
val generateApiVersion =
    tasks.register("generateApiVersion") {
        group = "openapi"
        val output = layout.buildDirectory.dir("generated/apiversion")
        inputs.file(rootSpec)
        outputs.dir(output)
        val specFile = rootSpec.asFile
        doLast {
            val version =
                Regex("""(?m)^info:\s*\n(?:\s+.*\n)*?\s+version:\s*([^\s#]+)""")
                    .find(specFile.readText())
                    ?.groupValues
                    ?.get(1)
                    ?: throw GradleException("info.version not found in $specFile")
            val dir =
                output
                    .get()
                    .dir("io/projectmagnest/core/openapi")
                    .asFile
                    .apply { mkdirs() }
            val source =
                listOf(
                    "package io.projectmagnest.core.openapi",
                    "",
                    "/** Generated from info.version of api-spec/src/main/openapi/magnest-api.yaml. Do not edit. */",
                    "object ApiVersion {",
                    "    const val CURRENT: String = \"$version\"",
                    "}",
                    "",
                )
            dir.resolve("ApiVersion.kt").writeText(source.joinToString("\n"))
        }
    }

kotlin.sourceSets.named("main") {
    generateApiTasks.forEach { task ->
        kotlin.srcDir(
            task.map {
                generatedSources.get().dir("${it.name.removePrefix("generateOpenApi").lowercase()}/src/main/kotlin")
            },
        )
    }
    kotlin.srcDir(generateApiVersion)
}

// The published description: one self-contained file. Other repositories generate clients from it.
val bundleOpenApiRaw =
    tasks.register<GenerateTask>("bundleOpenApiRaw") {
        group = "openapi"
        generatorName = "openapi-yaml"
        inputSpec = rootSpec
        inputs.dir(specDir)
        outputDir = layout.buildDirectory.dir("openapi-bundle")
        configOptions = mapOf("outputFile" to "magnest-api.yaml")
        globalProperties = mapOf("skipFormModel" to "false")
    }
val bundleOpenApi =
    tasks.register<Copy>("bundleOpenApi") {
        group = "openapi"
        description = "Bundles the OpenAPI description into build/openapi/magnest-api.yaml."
        from(bundleOpenApiRaw.map { "${it.outputDir.get()}/magnest-api.yaml" })
        into(layout.buildDirectory.dir("openapi"))
    }

val checkOpenApiCompatibility =
    tasks.register<OpenApiCompatibilityTask>("checkOpenApiCompatibility") {
        group = "verification"
        description = "Fails on breaking changes against api-spec/baseline/magnest-api.yaml (last release)."
        dependsOn(bundleOpenApi)
        baseline = layout.projectDirectory.file("baseline/magnest-api.yaml")
        current = layout.buildDirectory.file("openapi/magnest-api.yaml")
        report = layout.buildDirectory.file("reports/openapi/changes.md")
    }
tasks.named("check") { dependsOn(checkOpenApiCompatibility) }

tasks.register<Copy>("updateOpenApiBaseline") {
    group = "openapi"
    description = "Release step: makes the current description the baseline for compatibility checks."
    from(bundleOpenApi)
    into(layout.projectDirectory.dir("baseline"))
}

// The bundled description is also a build artifact for other repositories.
val openApiElements = configurations.consumable("openApiElements")
artifacts {
    add(
        openApiElements.name,
        bundleOpenApi.map {
            it.destinationDir.resolve("magnest-api.yaml")
        },
    ) { builtBy(bundleOpenApi) }
}

dependencies {
    api(libs.spring.web)
    api(libs.spring.context)
    api(libs.jakarta.validation.api)
    api(libs.jakarta.annotation.api)
    api(libs.jackson.module.kotlin)
}

// Generated code follows the generator's style; do not lint or format it.
tasks.withType<dev.detekt.gradle.Detekt>().configureEach { exclude { it.file.path.contains("generated") } }
