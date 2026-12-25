package io.projectmagnest.core.backup.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant

@Tag("CORE-UPD-8")
class CopyRulesTest {
    @Test
    fun `a copy id is the time in UTC and the version`() {
        CopyId.of(Instant.parse("2026-12-25T12:00:00.123Z"), "0.1.0-alpha.2").value shouldBe
            "20261225T120000Z_0.1.0-alpha.2"
        CopyId.of(Instant.parse("2026-12-25T12:00:00Z"), "dev").value shouldBe "20261225T120000Z_dev"
    }

    @Test
    fun `a copy id holds only a time and a version`() {
        listOf("../x", "20261225T120000Z_", "20261225T120000Z_latest", "20261225T120000Z_0.1.0/../..").forEach {
            CopyId.parseOrNull(it) shouldBe null
            shouldThrow<IllegalArgumentException> { CopyId(it) }
        }
    }

    @Test
    fun `the last 3 copies are kept`() {
        val copies = (1..5).map { manifest("2026122${it}T120000Z_0.1.0-alpha.$it") }.shuffled()
        CopyRules.toRemove(copies, keep = 3).map { it.value } shouldBe
            listOf("20261222T120000Z_0.1.0-alpha.2", "20261221T120000Z_0.1.0-alpha.1")
        CopyRules.toRemove(copies.take(2), keep = 3) shouldBe emptyList()
    }

    @Test
    fun `a copy needs room for the database, the data folder and a margin`() {
        CopyRules.requiredBytes(1000, 10) shouldBe 1010 + CopyRules.MARGIN_BYTES
    }

    private fun manifest(id: String) = CopyManifest(CopyId(id), "0.1.0-alpha.1", Instant.EPOCH, null, emptyList())
}
