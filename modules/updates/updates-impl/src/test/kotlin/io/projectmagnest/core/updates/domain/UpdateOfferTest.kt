package io.projectmagnest.core.updates.domain

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/** The examples of CORE-UPD-1 and CORE-UPD-3. */
@Tag("CORE-UPD-1")
@Tag("CORE-UPD-3")
class UpdateOfferTest {
    private fun releases(vararg versions: String) =
        versions.map { Release(checkNotNull(Version.parseOrNull(it)), null, "") }

    private fun offer(
        current: String,
        vararg published: String,
    ) = UpdateOffer.of(Version.parseOrNull(current), releases(*published))

    @Test
    fun `an alpha is offered the next alpha, then the stable version`() {
        offer("0.1.0-alpha.2", "0.1.0-alpha.1", "0.1.0-alpha.2", "0.1.0-alpha.3")?.target?.version.toString() shouldBe
            "0.1.0-alpha.3"
        offer("0.1.0-alpha.3", "0.1.0-alpha.3", "0.1.0")?.target?.version.toString() shouldBe "0.1.0"
    }

    @Test
    fun `an alpha is offered the newest version newer than its own, alpha or stable`() {
        offer("0.1.0-alpha.3", "0.1.0", "0.2.0-alpha.1")?.target?.version.toString() shouldBe "0.2.0-alpha.1"
    }

    @Test
    fun `a stable version is offered only stable versions`() {
        offer("0.1.0", "0.2.0-alpha.1", "0.2.0-alpha.2") shouldBe null
        offer("0.1.0", "0.2.0-alpha.2", "0.1.1")?.target?.version.toString() shouldBe "0.1.1"
    }

    @Test
    fun `the notes of every version between, newest first`() {
        offer("0.1.0-alpha.2", "0.1.0-alpha.4", "0.1.0-alpha.1", "0.1.0-alpha.3", "0.1.0-alpha.2")
            ?.releases
            ?.map { it.version.toString() } shouldBe listOf("0.1.0-alpha.4", "0.1.0-alpha.3")
    }

    @Test
    fun `nothing for an up-to-date server or a development build`() {
        offer("0.1.0", "0.1.0", "0.0.9") shouldBe null
        offer("dev", "0.1.0") shouldBe null
    }
}
