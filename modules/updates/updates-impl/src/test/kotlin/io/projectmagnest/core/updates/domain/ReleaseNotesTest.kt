package io.projectmagnest.core.updates.domain

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.updates.domain.ReleaseNotes.Kind
import io.projectmagnest.core.updates.domain.ReleaseNotes.Section
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("CORE-UPD-3")
class ReleaseNotesTest {
    /** As release-notes.sh and GitHub's generated list write them. */
    private val published =
        """
        Magnest 0.1.0-alpha.4, API 1.3.0.

        > [!WARNING]
        > This is an alpha, an early version for trying Magnest out.

        ## What admins have to do

        Download the new `compose.yaml` first.

        **Update by hand:** in the folder with `compose.yaml`, first make a copy …

        **Install:** download `compose.yaml` and `default.env.example` below …

        <!-- Release notes generated using configuration in .github/release.yml at abc -->

        ## What's Changed
        ### New
        * Tags for images and collections by @someone in https://github.com/projectmagnest/magnest-core/pull/12
        * Faster loading of large collections by @dependabot[bot] in https://github.com/projectmagnest/magnest-core/pull/13
        ### Fixed
        * The item view lost its place after closing by @someone in https://github.com/projectmagnest/magnest-core/pull/14
        ### Other changes
        * Release pipeline by @someone in https://github.com/projectmagnest/magnest-core/pull/1

        ## New Contributors
        * @someone made their first contribution in https://github.com/projectmagnest/magnest-core/pull/1

        **Full Changelog**: https://github.com/projectmagnest/magnest-core/compare/v0.1.0-alpha.3...v0.1.0-alpha.4
        """.trimIndent()

    @Test
    fun `reads the API version, what admins have to do and the changes without their authors`() {
        val notes = ReleaseNotes.parse(published)

        notes.apiVersion shouldBe "1.3.0"
        notes.adminNotes shouldBe "Download the new `compose.yaml` first."
        notes.sections shouldBe
            listOf(
                Section(Kind.NEW, listOf("Tags for images and collections", "Faster loading of large collections")),
                Section(Kind.FIXED, listOf("The item view lost its place after closing")),
                Section(Kind.OTHER, listOf("Release pipeline")),
            )
    }

    @Test
    fun `the usual update needs no note, and notes in another format give nothing`() {
        ReleaseNotes
            .parse(
                listOf(
                    "Magnest 0.1.0, API 1.2.0.",
                    "",
                    "## What admins have to do",
                    "",
                    "Nothing beyond the usual update.",
                ).joinToString(NEWLINE),
            ).adminNotes shouldBe
            null
        ReleaseNotes.parse(listOf("Just text", "* a bullet").joinToString(NEWLINE)) shouldBe
            ReleaseNotes(null, null, emptyList())
    }

    private companion object {
        const val NEWLINE = "\n"
    }
}
