package io.projectmagnest.core.architecture

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * Base class for the architecture test of an -impl module:
 * `class ArchitectureTest : ImplModuleArchitectureTest("users")` in src/test/kotlin.
 */
abstract class ImplModuleArchitectureTest(
    private val context: String,
) {
    private val classes: JavaClasses by lazy { importModuleClasses() }

    @Test
    fun `A1 hexagonal layers`() = MagnestRules.hexagonalLayers(context).check(classes)

    @Test
    fun `A2 domain is framework free`() =
        MagnestRules.domainIsFrameworkFree(context).allowEmptyShould(true).check(classes)

    @Test
    fun `A3 application is adapter free`() =
        MagnestRules.applicationIsAdapterFree(context).allowEmptyShould(true).check(classes)

    @Test
    fun `A4 other contexts only through api`() =
        MagnestRules.otherContextsOnlyThroughApi(context).allowEmptyShould(true).check(classes)

    @Test
    fun `A5 jooq only in persistence adapter`() = MagnestRules.jooqOnlyInPersistence(context).check(classes)

    @Test
    fun `A13 persistence helpers only in persistence adapter`() =
        MagnestRules.persistenceHelpersOnlyInPersistence(context).check(classes)

    @Test
    fun `A6 openapi only in rest adapter`() = MagnestRules.openApiOnlyInRest(context).check(classes)

    @Test
    fun `A7 only own openapi`() = MagnestRules.onlyOwnOpenApi(context).check(classes)

    @Test
    fun `A8 coding rules`() = MagnestRules.codingRules().forEach { it.check(classes) }

    @Test
    fun `A9 naming`() = MagnestRules.naming(context).forEach { it.check(classes) }

    @Test
    fun `A11 everything in context package`() =
        MagnestRules
            .everythingInPackage(
                MagnestArchitecture.contextPackage(context),
            ).allowEmptyShould(true)
            .check(classes)
}

/**
 * Base class for the architecture test of an -api module:
 * `class ArchitectureTest : ApiModuleArchitectureTest("users")` in src/test/kotlin.
 */
abstract class ApiModuleArchitectureTest(
    private val context: String,
) {
    private val classes: JavaClasses by lazy { importModuleClasses() }

    @Test
    fun `A10 api module is plain`() = MagnestRules.apiModuleIsPlain(context).allowEmptyShould(true).check(classes)

    @Test
    fun `A8 coding rules`() = MagnestRules.codingRules().forEach { it.check(classes) }

    @Test
    fun `A11 everything in api package`() =
        MagnestRules.everythingInPackage(MagnestArchitecture.apiPackage(context)).allowEmptyShould(true).check(classes)
}

/**
 * Imports exactly the production classes of the module under test. The Gradle convention plugin passes
 * their directories in the system property `magnest.archunit.classes`.
 */
internal fun importModuleClasses(): JavaClasses {
    val dirs =
        System
            .getProperty(CLASSES_PROPERTY)
            ?.split(File.pathSeparator)
            ?.filter { it.isNotBlank() }
            ?.map { Path.of(it) }
            ?.filter { Files.isDirectory(it) }
            ?: error("System property $CLASSES_PROPERTY is not set. Run the test through Gradle.")
    return ClassFileImporter().withImportOption(ImportOption.DoNotIncludeTests()).importPaths(dirs)
}

private const val CLASSES_PROPERTY = "magnest.archunit.classes"
