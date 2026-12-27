package io.projectmagnest.core.content.adapter.outbound.persistence

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.adapter.inbound.rest.ContentComponentTestBase
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.dao.DataIntegrityViolationException
import java.util.UUID

/**
 * What the database itself guarantees about sections, whatever the code does: an image's section belongs to the
 * collection of its row, deleting a section never deletes a row, and sections go with their collection.
 */
@ComponentTest
class SectionTablesComponentTest : ContentComponentTestBase() {
    private fun section(
        collection: UUID,
        name: String,
    ): UUID =
        UUID.randomUUID().also {
            dsl.execute(
                "INSERT INTO content.section (id, collection_id, name, created_at, sort_at) VALUES (?, ?, ?, now(), now())",
                it,
                collection,
                name,
            )
        }

    private fun sectionOf(
        collection: UUID,
        item: UUID,
    ): Any? =
        dsl.fetchValue(
            "SELECT section_id FROM content.collection_item WHERE collection_id = ? AND item_id = ?",
            collection,
            item,
        )

    private fun place(
        collection: UUID,
        item: UUID,
        section: UUID,
    ) = dsl.execute(
        "UPDATE content.collection_item SET section_id = ? WHERE collection_id = ? AND item_id = ?",
        section,
        collection,
        item,
    )

    @Test
    @Tag("CORE-SEC-1")
    fun `a row can only name a section of its own collection`() {
        val portraits = api.createCollection(mark, "Portraits")
        val skies = api.createCollection(mark, "Skies")
        val annas = api.createCollection(anna, "Anna's")
        val (image) = saveAll(mark, "a", collectionId = portraits)
        val lighting = section(portraits, "Lighting")

        place(portraits, image, lighting) shouldBe 1
        sectionOf(portraits, image) shouldBe lighting
        listOf(section(skies, "Clouds"), section(annas, "Lighting"), UUID.randomUUID()).forEach { other ->
            shouldThrow<DataIntegrityViolationException> { place(portraits, image, other) }
        }
        sectionOf(portraits, image) shouldBe lighting
    }

    @Test
    @Tag("CORE-SEC-4")
    fun `section names are unique inside a collection ignoring case, and may repeat across collections`() {
        val portraits = api.createCollection(mark, "Portraits")
        val skies = api.createCollection(mark, "Skies")
        section(portraits, "Lighting")
        section(skies, "Lighting")

        shouldThrow<DataIntegrityViolationException> { section(portraits, "LIGHTING") }
    }

    @Test
    @Tag("CORE-SEC-8")
    fun `deleting a section keeps every row and only clears the section`() {
        val portraits = api.createCollection(mark, "Portraits")
        val images = saveAll(mark, "a", "b", collectionId = portraits)
        val lighting = section(portraits, "Lighting")
        images.forEach { place(portraits, it, lighting) }

        dsl.execute("DELETE FROM content.section WHERE id = ?", lighting)

        images.forEach { sectionOf(portraits, it) shouldBe null }
        dsl.fetchCount(dsl.selectFrom("content.collection_item")) shouldBe 2
    }

    @Test
    @Tag("CORE-SEC-10")
    fun `a collection deleted forever takes its sections and rows along, the images stay`() {
        val portraits = api.createCollection(mark, "Portraits")
        val (image) = saveAll(mark, "a", collectionId = portraits)
        place(portraits, image, section(portraits, "Lighting"))

        dsl.execute("DELETE FROM content.collection WHERE id = ?", portraits)

        dsl.fetchCount(dsl.selectFrom("content.section")) shouldBe 0
        dsl.fetchCount(dsl.selectFrom("content.collection_item")) shouldBe 0
        dsl.fetchCount(dsl.selectFrom("content.item")) shouldBe 1
    }
}
