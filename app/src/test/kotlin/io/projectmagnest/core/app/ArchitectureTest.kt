package io.projectmagnest.core.app

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import io.projectmagnest.core.architecture.MagnestArchitecture
import io.projectmagnest.core.architecture.MagnestRules
import org.junit.jupiter.api.Test

/** Rules that need all contexts at once, checked on the assembled application. */
class ArchitectureTest {
    private val classes =
        ClassFileImporter()
            .withImportOption(ImportOption.DoNotIncludeTests())
            .importPackages(MagnestArchitecture.ROOT)

    @Test
    fun `A12 contexts are free of cycles`() {
        MagnestRules.contextsFreeOfCycles().check(classes)
    }
}
