package io.projectmagnest.build

import org.flywaydb.core.Flyway
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SkipWhenEmpty
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.IgnoreEmptyDirectories
import org.jooq.codegen.GenerationTool
import org.jooq.meta.jaxb.Configuration
import org.jooq.meta.jaxb.Database
import org.jooq.meta.jaxb.Generate
import org.jooq.meta.jaxb.Generator
import org.jooq.meta.jaxb.Target
import org.postgresql.ds.PGSimpleDataSource
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

/**
 * Generates jOOQ classes for one module's Postgres schema.
 *
 * Starts a throw-away Postgres in Docker (Testcontainers), applies the module's Flyway migrations,
 * and generates Kotlin classes for the module's schema only. Needs a running Docker daemon.
 * The task is cacheable: it runs again only when migrations change.
 */
@CacheableTask
abstract class JooqCodegenTask : DefaultTask() {
    @get:InputDirectory
    @get:SkipWhenEmpty
    @get:IgnoreEmptyDirectories
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val migrations: DirectoryProperty

    /** Postgres schema owned by the module; equals the context name. */
    @get:Input
    abstract val schema: Property<String>

    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    abstract val postgresImage: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val previousLoader = Thread.currentThread().contextClassLoader
        Thread.currentThread().contextClassLoader = javaClass.classLoader
        try {
            PostgreSQLContainer(DockerImageName.parse(postgresImage.get()).asCompatibleSubstituteFor("postgres"))
                .use { postgres ->
                    postgres.start()
                    val dataSource = PGSimpleDataSource().apply {
                        setUrl(postgres.jdbcUrl)
                        user = postgres.username
                        password = postgres.password
                    }
                    Flyway.configure(javaClass.classLoader)
                        .dataSource(dataSource)
                        .locations("filesystem:${migrations.get().asFile.absolutePath}")
                        .load()
                        .migrate()
                    dataSource.connection.use { connection ->
                        val tool = GenerationTool()
                        tool.setConnection(connection)
                        tool.run(configuration())
                    }
                }
        } finally {
            Thread.currentThread().contextClassLoader = previousLoader
        }
    }

    private fun configuration(): Configuration =
        Configuration().withGenerator(
            Generator()
                .withName("org.jooq.codegen.KotlinGenerator")
                .withDatabase(
                    Database()
                        .withName("org.jooq.meta.postgres.PostgresDatabase")
                        .withInputSchema(schema.get())
                        .withExcludes("flyway_schema_history"),
                ).withGenerate(
                    Generate()
                        .withRecords(true)
                        .withPojos(false)
                        .withDaos(false)
                        .withKotlinNotNullRecordAttributes(true)
                        .withJavaTimeTypes(true),
                ).withTarget(
                    Target()
                        .withPackageName(packageName.get())
                        .withDirectory(outputDirectory.get().asFile.absolutePath)
                        .withClean(true),
                ),
        )
}
