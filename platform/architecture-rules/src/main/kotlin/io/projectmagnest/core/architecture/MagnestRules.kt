package io.projectmagnest.core.architecture

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.library.Architectures.layeredArchitecture
import com.tngtech.archunit.library.GeneralCodingRules
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition
import io.projectmagnest.core.architecture.MagnestArchitecture.COMMON
import io.projectmagnest.core.architecture.MagnestArchitecture.CONTEXTS
import io.projectmagnest.core.architecture.MagnestArchitecture.OPENAPI
import io.projectmagnest.core.architecture.MagnestArchitecture.PERSISTENCE
import io.projectmagnest.core.architecture.MagnestArchitecture.adapterPackage
import io.projectmagnest.core.architecture.MagnestArchitecture.apiPackage
import io.projectmagnest.core.architecture.MagnestArchitecture.applicationPackage
import io.projectmagnest.core.architecture.MagnestArchitecture.configPackage
import io.projectmagnest.core.architecture.MagnestArchitecture.domainPackage
import io.projectmagnest.core.architecture.MagnestArchitecture.jooqPackage
import io.projectmagnest.core.architecture.MagnestArchitecture.openApiPackage

/**
 * The architecture rules of magnest-core. Each rule has an id (A1, A2, ...) that is used in
 * platform/architecture-rules/docs/rules.md and in the code-organization skill.
 */
@Suppress("TooManyFunctions")
object MagnestRules {
    /** Libraries that the domain may use besides the Kotlin and Java standard libraries. */
    private val DOMAIN_ALLOWED = arrayOf("java..", "kotlin..", "org.jetbrains.annotations..", "$COMMON..")

    /** A1: hexagonal layers inside an -impl module. */
    fun hexagonalLayers(context: String): ArchRule =
        layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .withOptionalLayers(true)
            .layer("Domain")
            .definedBy("${domainPackage(context)}..")
            .layer("Application")
            .definedBy("${applicationPackage(context)}..")
            .layer("Adapters")
            .definedBy("${adapterPackage(context)}..")
            .layer("Config")
            .definedBy("${configPackage(context)}..")
            .whereLayer("Config")
            .mayNotBeAccessedByAnyLayer()
            .whereLayer("Adapters")
            .mayOnlyBeAccessedByLayers("Config")
            .whereLayer("Application")
            .mayOnlyBeAccessedByLayers("Adapters", "Config")
            .whereLayer("Domain")
            .mayOnlyBeAccessedByLayers("Application", "Adapters", "Config")
            .because("A1: dependencies point inwards: adapters -> application -> domain")

    /** A2: the domain is plain Kotlin. */
    fun domainIsFrameworkFree(context: String): ArchRule =
        classes()
            .that()
            .resideInAPackage("${domainPackage(context)}..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage(
                "${domainPackage(context)}..",
                "${apiPackage(context)}..",
                *DOMAIN_ALLOWED,
            ).because("A2: the domain must not know Spring, jOOQ, HTTP or other contexts")

    /** A3: the application layer knows no web, persistence or generated code. */
    fun applicationIsAdapterFree(context: String): ArchRule =
        noClasses()
            .that()
            .resideInAPackage("${applicationPackage(context)}..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                "org.springframework.web..",
                "org.springframework.http..",
                "jakarta.servlet..",
                "org.jooq..",
                "tools.jackson..",
                "com.fasterxml.jackson..",
                "$OPENAPI..",
            ).because("A3: use cases talk to the outside world only through ports")

    /** A4: a context uses other contexts only through their -api packages. */
    fun otherContextsOnlyThroughApi(context: String): ArchRule {
        val forbidden =
            CONTEXTS.filter { it != context }.flatMap { other ->
                listOf(
                    "${domainPackage(other)}..",
                    "${applicationPackage(other)}..",
                    "${adapterPackage(other)}..",
                    "${configPackage(other)}..",
                )
            }
        return noClasses()
            .that()
            .resideInAPackage("${MagnestArchitecture.contextPackage(context)}..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(*forbidden.toTypedArray())
            .because("A4: other contexts are reached only through their -api module (facades and events)")
    }

    /** A5: generated jOOQ classes stay in the persistence adapter. */
    fun jooqOnlyInPersistence(context: String): ArchRule =
        noClasses()
            .that()
            .resideOutsideOfPackage("${adapterPackage(context)}.outbound.persistence..")
            .and()
            .resideInAPackage("${MagnestArchitecture.contextPackage(context)}..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("${jooqPackage(context)}..", "org.jooq..")
            .allowEmptyShould(true)
            .because("A5: only the persistence adapter talks SQL")

    /** A6: generated OpenAPI classes stay in the REST adapter, and only the own context's ones. */
    fun openApiOnlyInRest(context: String): ArchRule =
        noClasses()
            .that()
            .resideOutsideOfPackage("${adapterPackage(context)}.inbound.rest..")
            .and()
            .resideInAPackage("${MagnestArchitecture.contextPackage(context)}..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("$OPENAPI..")
            .allowEmptyShould(true)
            .because("A6: the HTTP contract is translated to application types at the REST adapter")

    /** A7: a context implements only its own part of the HTTP contract. */
    fun onlyOwnOpenApi(context: String): ArchRule {
        val others = CONTEXTS.filter { it != context }.map { "${openApiPackage(it)}.." }
        return noClasses()
            .that()
            .resideInAPackage("${MagnestArchitecture.contextPackage(context)}..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(*others.toTypedArray())
            .allowEmptyShould(true)
            .because("A7: each context owns its own endpoints")
    }

    /** A8: no field injection, no java.util.logging, no generic exceptions, no System.out. */
    fun codingRules(): List<ArchRule> =
        listOf(
            GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION,
            GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING,
            GeneralCodingRules.NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS,
            GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS,
        ).map { it.allowEmptyShould(true) }

    /** A9: naming of use cases and REST controllers. */
    fun naming(context: String): List<ArchRule> =
        listOf(
            classes()
                .that()
                .resideInAPackage("${applicationPackage(context)}.usecase..")
                .and()
                .areTopLevelClasses()
                .and(notKotlinFileFacade())
                .should()
                .haveSimpleNameEndingWith("UseCase")
                .orShould()
                .haveSimpleNameEndingWith("Command")
                .orShould()
                .haveSimpleNameEndingWith("Query")
                .orShould()
                .haveSimpleNameEndingWith("Result")
                .allowEmptyShould(true)
                .because("A9: one use case per class, <Verb><Noun>UseCase, with its <..>Command/Query/Result types"),
            classes()
                .that()
                .resideInAPackage("${adapterPackage(context)}.inbound.rest..")
                .and()
                .areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
                .should()
                .haveSimpleNameEndingWith("Controller")
                .allowEmptyShould(true)
                .because("A9: REST adapters are named <Thing>Controller"),
            classes()
                .that()
                .resideInAPackage("${applicationPackage(context)}.port..")
                .and()
                .areTopLevelClasses()
                .and(notKotlinFileFacade())
                .should()
                .beInterfaces()
                .allowEmptyShould(true)
                .because("A9: outbound ports are interfaces"),
        )

    /** A10: -api modules hold contracts only: no Spring, no persistence, no web. */
    fun apiModuleIsPlain(context: String): ArchRule =
        classes()
            .that()
            .resideInAPackage("${apiPackage(context)}..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage(
                "${apiPackage(context)}..",
                *CONTEXTS.map { "${apiPackage(it)}.." }.toTypedArray(),
                *DOMAIN_ALLOWED,
            ).because("A10: an -api module is a plain Kotlin contract")

    /** A11: everything a module ships lives under its own root package. */
    fun everythingInPackage(packageName: String): ArchRule =
        classes()
            .should()
            .resideInAPackage("$packageName..")
            .because("A11: the module's package root is $packageName")

    /** A12: contexts do not depend on each other in a cycle, not even through their -api modules. */
    fun contextsFreeOfCycles(): ArchRule =
        SlicesRuleDefinition
            .slices()
            .matching("${MagnestArchitecture.ROOT}.(*)..")
            .should()
            .beFreeOfCycles()
            .because("A12: a cycle between contexts means they are one context, or need an event instead of a call")

    /** A13: the shared jOOQ helpers (platform:persistence, e.g. keyset paging) stay in the persistence adapter. */
    fun persistenceHelpersOnlyInPersistence(context: String): ArchRule =
        noClasses()
            .that()
            .resideOutsideOfPackage("${adapterPackage(context)}.outbound.persistence..")
            .and()
            .resideInAPackage("${MagnestArchitecture.contextPackage(context)}..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("$PERSISTENCE..")
            .allowEmptyShould(true)
            .because("A13: platform:persistence is SQL; use cases see only platform:common's Page and PageRequest")

    private fun notKotlinFileFacade(): DescribedPredicate<JavaClass> =
        DescribedPredicate.describe("not a Kotlin file facade") { !it.simpleName.endsWith("Kt") }
}
