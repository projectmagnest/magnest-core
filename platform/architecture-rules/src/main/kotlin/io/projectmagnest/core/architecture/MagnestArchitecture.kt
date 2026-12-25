package io.projectmagnest.core.architecture

/** Package names shared by the architecture rules. See docs/rules.md. */
object MagnestArchitecture {
    const val ROOT = "io.projectmagnest.core"
    const val COMMON = "$ROOT.common"
    const val OPENAPI = "$ROOT.openapi"
    const val PERSISTENCE = "$ROOT.persistence"

    val CONTEXTS = listOf("setup", "users", "auth", "content", "canvas", "sharing", "storage", "backup", "updates")

    fun contextPackage(context: String) = "$ROOT.$context"

    fun apiPackage(context: String) = "$ROOT.$context.api"

    fun domainPackage(context: String) = "$ROOT.$context.domain"

    fun applicationPackage(context: String) = "$ROOT.$context.application"

    fun adapterPackage(context: String) = "$ROOT.$context.adapter"

    fun configPackage(context: String) = "$ROOT.$context.config"

    fun jooqPackage(context: String) = "$ROOT.$context.adapter.outbound.persistence.jooq"

    fun openApiPackage(context: String) = "$OPENAPI.$context"
}
