package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.adapter.inbound.schedule.ContentCleanupJob
import io.projectmagnest.core.content.elementsList
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.ResultActionsDsl
import tools.jackson.databind.JsonNode
import java.time.Duration
import java.util.UUID

@ComponentTest
class SectionsComponentTest : ContentComponentTestBase() {
    @Autowired private lateinit var cleanupJob: ContentCleanupJob

    private fun sections(collection: UUID) = "/api/v1/collections/$collection/sections"

    private fun createSection(
        collection: UUID,
        name: String,
        user: UUID = mark,
    ): UUID {
        clock.advance()
        return UUID.fromString(api.read(api.post(user, sections(collection), """{"name":"$name"}"""))["id"].asString())
    }

    private fun move(
        collection: UUID,
        section: UUID?,
        vararg items: UUID,
        user: UUID = mark,
    ): ResultActionsDsl {
        val placements =
            items.joinToString(",") { item ->
                """{"itemId":"$item"""" + (section?.let { ""","sectionId":"$it"""" } ?: "") + "}"
            }
        return api.post(user, "/api/v1/collections/$collection/item-sections", """{"items":[$placements]}""")
    }

    private fun cards(collection: UUID): List<JsonNode> =
        api.getJson(mark, "${sections(collection)}?limit=100")["items"].elementsList()

    private fun cardIds(collection: UUID) = api.walk(mark, sections(collection), limit = 2)

    private fun sectionItems(
        collection: UUID,
        section: UUID,
    ) = api.walk(mark, "${sections(collection)}/$section/items")

    private fun outsideIds(collection: UUID): List<UUID> {
        val ids = mutableListOf<UUID>()
        var after: String? = null
        do {
            val page =
                api.getJson(
                    mark,
                    "/api/v1/collections/$collection/items?outsideSections=true&limit=2" +
                        (after?.let { "&after=$it" } ?: ""),
                )
            page["items"].elementsList().forEach { ids += UUID.fromString(it["id"].asString()) }
            after = page["nextCursor"]?.takeUnless { it.isNull }?.asString()
        } while (after != null)
        return ids
    }

    private fun sectionIn(
        item: UUID,
        collection: UUID,
    ): String? =
        api
            .getJson(mark, "/api/v1/items/$item")["collections"]
            .elementsList()
            .first { it["id"].asString() == collection.toString() }["section"]
            ?.get("id")
            ?.asString()

    @Test
    @Tag("CORE-SEC-1")
    fun `cards show name, count without the trash and newest image, newest addition else creation first`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val (a, b, c) = saveAll(mark, "a", "b", "c", collectionId = palette)
        val leaves = createSection(palette, "Leaves")
        val hills = createSection(palette, "Hills")
        val empty = createSection(palette, "Empty")
        move(palette, leaves, a, b).andExpect { status { isOk() } }
        move(palette, hills, c)
        api.post(mark, "/api/v1/items/trash", ids(b))

        // Q1 A: a section's place is the newest of its creation and of its images' additions to the collection, so
        // sorting old images into sections does not reorder the cards: newest created first.
        cardIds(palette) shouldContainExactly listOf(empty, hills, leaves)
        val (emptyCard, hillsCard, leavesCard) = cards(palette)
        leavesCard["name"].asString() shouldBe "Leaves"
        leavesCard["imageCount"].asLong() shouldBe 1
        leavesCard["newestImage"]["id"].asString() shouldBe a.toString()
        hillsCard["newestImage"]["id"].asString() shouldBe c.toString()
        emptyCard["imageCount"].asLong() shouldBe 0
        emptyCard["newestImage"].absent() shouldBe true

        // Saving a new image into a section is an addition: that section comes first.
        clock.advance(Duration.ofMinutes(1))
        api.upload(mark, "d", collectionId = palette).andExpect { status { isCreated() } }
        val (d) = saveAll(mark, "e", collectionId = palette)
        move(palette, leaves, d)
        cardIds(palette) shouldContainExactly listOf(leaves, empty, hills)

        api.getJson(mark, "/api/v1/collections/$palette").let {
            it["imageCount"].asLong() shouldBe 4
            it["sectionCount"].asLong() shouldBe 3
            it["imagesOutsideSections"].asLong() shouldBe 1
        }
        api.getJson(mark, "/api/v1/collections")["items"][0]["sectionCount"].asLong() shouldBe 3
    }

    @Test
    @Tag("CORE-SEC-1")
    fun `undo of a move gives the cards their old order back exactly`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val leaves = createSection(palette, "Leaves")
        val hills = createSection(palette, "Hills")
        clock.advance(Duration.ofMinutes(1))
        val (newest) = saveAll(mark, "a", collectionId = palette)
        cardIds(palette) shouldContainExactly listOf(hills, leaves)

        val before = api.read(move(palette, leaves, newest))["items"]
        cardIds(palette) shouldContainExactly listOf(leaves, hills)
        before.size() shouldBe 1
        before[0]["sectionId"].absent() shouldBe true
        move(palette, null, newest)

        cardIds(palette) shouldContainExactly listOf(hills, leaves)
    }

    @Test
    @Tag("CORE-SEC-2")
    fun `outside sections lists only the images in no section, newest addition first, the whole grid lists all`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val (a, b, c, d) = saveAll(mark, "a", "b", "c", "d", collectionId = palette)
        val leaves = createSection(palette, "Leaves")
        move(palette, leaves, b, d)

        outsideIds(palette) shouldContainExactly listOf(c, a)
        // Older clients read the whole collection: every image, as before.
        api.walk(mark, "/api/v1/collections/$palette/items") shouldContainExactly listOf(d, c, b, a)
        move(palette, leaves, a, c)
        outsideIds(palette) shouldBe emptyList()
    }

    @Test
    @Tag("CORE-SEC-3")
    fun `a section lists its images newest addition first, and the item view moves through it only`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val (a, b, c, d) = saveAll(mark, "a", "b", "c", "d", collectionId = palette)
        val leaves = createSection(palette, "Leaves")
        move(palette, leaves, a, c, d)

        sectionItems(palette, leaves) shouldContainExactly listOf(d, c, a)
        api.getJson(mark, "${sections(palette)}/$leaves").let {
            it["name"].asString() shouldBe "Leaves"
            it["imageCount"].asLong() shouldBe 3
            it["collectionId"].asString() shouldBe palette.toString()
        }
        api.getJson(mark, "/api/v1/items/$c?in=section&collectionId=$palette&sectionId=$leaves").let {
            it["previousId"].asString() shouldBe d.toString()
            it["nextId"].asString() shouldBe a.toString()
            it["position"].asLong() shouldBe 2
            it["count"].asLong() shouldBe 3
        }
        api.getJson(mark, "/api/v1/items/$b?in=section&collectionId=$palette&sectionId=$leaves").let {
            it["position"].absent() shouldBe true
        }
        api.getJson(mark, "/api/v1/items/$b?in=outside-sections&collectionId=$palette").let {
            it["count"].asLong() shouldBe 1
            it["previousId"].absent() shouldBe true
            it["nextId"].absent() shouldBe true
        }
        api.get(mark, "/api/v1/items/$b?in=section&collectionId=$palette&sectionId=${UUID.randomUUID()}").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.section-not-found") }
        }
    }

    @Test
    @Tag("CORE-SEC-4")
    fun `names are required, short and unique in the collection ignoring case, and a new section is empty`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val skies = api.createCollection(mark, "Night skies")
        api.post(mark, sections(palette), """{"name":"  Leaves "}""").andExpect {
            status { isCreated() }
            jsonPath("$.name") { value("Leaves") }
            jsonPath("$.imageCount") { value(0) }
            jsonPath("$.newestImage") { doesNotExist() }
        }
        api.post(mark, sections(palette), """{"name":"LEAVES"}""").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("content.section-name-taken") }
        }
        api.post(mark, sections(skies), """{"name":"Leaves"}""").andExpect { status { isCreated() } }
        listOf("   ", "x".repeat(101)).forEach { name ->
            api.post(mark, sections(palette), """{"name":"$name"}""").andExpect {
                status { isUnprocessableContent() }
                jsonPath("$.code") { value("content.section-name-invalid") }
            }
        }
        api.post(mark, sections(palette), """{"name":"${"x".repeat(100)}"}""").andExpect { status { isCreated() } }
        api.post(mark, sections(UUID.randomUUID()), """{"name":"Hills"}""").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.collection-not-found") }
        }
    }

    @Test
    @Tag("CORE-SEC-5")
    fun `moving puts images into, between and out of sections, answers where they were, keeps the list order`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val skies = api.createCollection(mark, "Night skies")
        val (a, b) = saveAll(mark, "a", "b", collectionId = palette)
        val (outsider) = saveAll(mark, "c", collectionId = skies)
        val leaves = createSection(palette, "Leaves")
        val hills = createSection(palette, "Hills")
        val collectionsBefore = api.walk(mark, "/api/v1/collections")

        move(palette, leaves, a, b).andExpect { jsonPath("$.items.length()") { value(2) } }
        val answer = api.read(move(palette, hills, a, b, outsider))["items"].elementsList()
        answer.map { it["itemId"].asString() to it["sectionId"].asString() } shouldContainExactlyInAnyOrder
            listOf(a.toString() to leaves.toString(), b.toString() to leaves.toString())
        sectionIn(a, palette) shouldBe hills.toString()
        // Moving again into the same section changes nothing and answers nothing.
        api.read(move(palette, hills, a))["items"].size() shouldBe 0

        move(palette, null, b)
        sectionIn(b, palette) shouldBe null
        api.walk(mark, "/api/v1/collections/$palette/items") shouldContainExactly listOf(b, a)
        api.walk(mark, "/api/v1/collections") shouldContainExactly collectionsBefore
    }

    @Test
    @Tag("CORE-SEC-5")
    fun `a section of another collection, or one that does not exist, is refused and nothing moves`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val skies = api.createCollection(mark, "Night skies")
        val (a) = saveAll(mark, "a", collectionId = palette)
        val clouds = createSection(skies, "Clouds")

        listOf(clouds, UUID.randomUUID()).forEach { other ->
            move(palette, other, a).andExpect {
                status { isNotFound() }
                jsonPath("$.code") { value("content.section-not-found") }
            }
        }
        sectionIn(a, palette) shouldBe null
        api.post(mark, "/api/v1/collections/$palette/item-sections", """{"items":[]}""").andExpect {
            jsonPath("$.code") { value("content.too-many-items") }
        }
    }

    @Test
    @Tag("CORE-SEC-6")
    fun `the item view names the section of the image in each collection`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val skies = api.createCollection(mark, "Night skies")
        val (a) = saveAll(mark, "a", collectionId = palette)
        api.post(mark, "/api/v1/collections/$skies/items", """{"items":[{"itemId":"$a"}]}""")
        val leaves = createSection(palette, "Leaves")
        move(palette, leaves, a)

        val chips = api.getJson(mark, "/api/v1/items/$a")["collections"].elementsList()
        chips.map { it["name"].asString() } shouldContainExactly listOf("Autumn palette", "Night skies")
        chips[0]["section"]["name"].asString() shouldBe "Leaves"
        chips[0]["section"]["id"].asString() shouldBe leaves.toString()
        chips[1]["section"].absent() shouldBe true
    }

    @Test
    @Tag("CORE-SEC-7")
    fun `renaming follows the rules for names, also only changing upper and lower case`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val leaves = createSection(palette, "Leaves")
        createSection(palette, "Hills")

        api.put(mark, "${sections(palette)}/$leaves", """{"name":"leaves"}""").andExpect {
            status { isOk() }
            jsonPath("$.name") { value("leaves") }
        }
        api.put(mark, "${sections(palette)}/$leaves", """{"name":"HILLS"}""").andExpect {
            jsonPath("$.code") { value("content.section-name-taken") }
        }
        api.put(mark, "${sections(palette)}/$leaves", """{"name":" "}""").andExpect {
            jsonPath("$.code") { value("content.section-name-invalid") }
        }
        api.put(mark, "${sections(palette)}/${UUID.randomUUID()}", """{"name":"New"}""").andExpect {
            jsonPath("$.code") { value("content.section-not-found") }
        }
    }

    @Test
    @Tag("CORE-SEC-8")
    fun `deleting keeps the images in the collection, and undo puts section and images back as they were`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val (a, b, c, d) = saveAll(mark, "a", "b", "c", "d", collectionId = palette)
        val dunes = createSection(palette, "Dunes")
        val waves = createSection(palette, "Waves")
        move(palette, dunes, a, b, c, d)
        api.post(mark, "/api/v1/items/trash", ids(d))
        val cardsBefore = cardIds(palette)

        api.mockDelete(mark, "${sections(palette)}/$dunes").andExpect {
            status { isOk() }
            jsonPath("$.imagesMovedBack") { value(3) }
        }
        cardIds(palette) shouldContainExactly listOf(waves)
        outsideIds(palette) shouldContainExactly listOf(c, b, a)
        api.getJson(mark, "/api/v1/collections/$palette")["imageCount"].asLong() shouldBe 3

        // Meanwhile: b moved to another section, c taken out of the collection, the name given to a new section.
        move(palette, waves, b)
        api.post(mark, "/api/v1/collections/$palette/items/removal", ids(c))
        val newDunes = createSection(palette, "Dunes")

        api.post(mark, "${sections(palette)}/$dunes/restore", "").andExpect {
            status { isOk() }
            jsonPath("$.id") { value(dunes.toString()) }
            jsonPath("$.name") { value("Dunes 2") }
            jsonPath("$.imageCount") { value(1) }
        }
        sectionItems(palette, dunes) shouldContainExactly listOf(a)
        sectionIn(b, palette) shouldBe waves.toString()
        api.walk(mark, "/api/v1/collections/$palette/items") shouldContainExactly listOf(b, a)
        api.post(mark, "/api/v1/items/restore", ids(d))
        sectionItems(palette, dunes) shouldContainExactly listOf(d, a)
        cardIds(palette) shouldContainExactly (listOf(newDunes) + cardsBefore)

        api.post(mark, "${sections(palette)}/$dunes/restore", "").andExpect { status { isNotFound() } }
    }

    @Test
    @Tag("CORE-SEC-8")
    fun `a deleted section can be put back for one hour, then it is forgotten`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val dunes = createSection(palette, "Dunes")
        val waves = createSection(palette, "Waves")
        api.mockDelete(mark, "${sections(palette)}/$dunes")
        api.mockDelete(mark, "${sections(palette)}/$waves")

        clock.advance(Duration.ofMinutes(59))
        api.post(mark, "${sections(palette)}/$dunes/restore", "").andExpect { status { isOk() } }
        clock.advance(Duration.ofMinutes(2))
        api.post(mark, "${sections(palette)}/$waves/restore", "").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.section-not-found") }
        }
        cleanupJob.run()
        dsl.fetchCount(dsl.selectFrom("content.deleted_section")) shouldBe 0
    }

    @Test
    @Tag("CORE-SEC-9")
    fun `saving goes straight into a section of the chosen collection, and only of that one`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val skies = api.createCollection(mark, "Night skies")
        val leaves = createSection(palette, "Leaves")
        val clouds = createSection(skies, "Clouds")

        val saved =
            UUID.fromString(
                api.read(api.upload(mark, "a", collectionId = palette, sectionId = leaves))["item"]["id"].asString(),
            )
        sectionItems(palette, leaves) shouldContainExactly listOf(saved)
        listOf(
            api.upload(mark, "b", collectionId = palette, sectionId = clouds),
            api.upload(mark, "c", sectionId = leaves),
            api.upload(mark, "d", collectionId = palette, sectionId = UUID.randomUUID()),
        ).forEach {
            it.andExpect {
                status { isNotFound() }
                jsonPath("$.code") { value("content.section-not-found") }
            }
        }
        api.walk(mark, "/api/v1/library/items") shouldContainExactly listOf(saved)
    }

    @Test
    @Tag("CORE-SEC-10")
    fun `trash and restore keep sections, and an image whose section was deleted meanwhile is back in none`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val (a, b) = saveAll(mark, "a", "b", collectionId = palette)
        val leaves = createSection(palette, "Leaves")
        val hills = createSection(palette, "Hills")
        move(palette, leaves, a)
        move(palette, hills, b)

        api.mockDelete(mark, "/api/v1/collections/$palette")
        api.get(mark, sections(palette)).andExpect { status { isNotFound() } }
        api.post(mark, "/api/v1/collections/$palette/restore", "")
        cardIds(palette) shouldContainExactlyInAnyOrder listOf(leaves, hills)
        sectionItems(palette, leaves) shouldContainExactly listOf(a)

        api.post(mark, "/api/v1/items/trash", ids(a, b))
        api.mockDelete(mark, "${sections(palette)}/$hills")
        clock.advance(Duration.ofHours(2))
        api.post(mark, "/api/v1/items/restore", ids(a, b))
        sectionIn(a, palette) shouldBe leaves.toString()
        sectionIn(b, palette) shouldBe null
    }

    @Test
    @Tag("CORE-COL-6")
    fun `removing from a collection answers the section, and undo puts the image back into it, or into none if gone`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val (a, b) = saveAll(mark, "a", "b", collectionId = palette)
        val leaves = createSection(palette, "Leaves")
        val hills = createSection(palette, "Hills")
        move(palette, leaves, a)
        move(palette, hills, b)

        val removed = api.read(api.post(mark, "/api/v1/collections/$palette/items/removal", ids(a, b)))["items"]
        removed.elementsList().associate { it["itemId"].asString() to it["sectionId"].asString() } shouldBe
            mapOf(a.toString() to leaves.toString(), b.toString() to hills.toString())
        cards(palette).map { it["imageCount"].asLong() } shouldBe listOf(0L, 0L)
        api.mockDelete(mark, "${sections(palette)}/$hills")

        api.post(mark, "/api/v1/collections/$palette/items", """{"items":$removed}""").andExpect {
            status { isNoContent() }
        }
        sectionIn(a, palette) shouldBe leaves.toString()
        sectionIn(b, palette) shouldBe null
        api.walk(mark, "/api/v1/collections/$palette/items") shouldContainExactly listOf(b, a)
    }

    @Test
    @Tag("CORE-SEC-1")
    fun `nobody reads, changes or fills another user's sections`() {
        val palette = api.createCollection(mark, "Autumn palette")
        val (a) = saveAll(mark, "a", collectionId = palette)
        val leaves = createSection(palette, "Leaves")
        move(palette, leaves, a)
        val own = api.createCollection(anna, "Anna's")
        val (annas) = saveAll(anna, "x", collectionId = own)
        val section = "${sections(palette)}/$leaves"

        listOf(
            api.get(anna, sections(palette)),
            api.get(anna, section),
            api.get(anna, "$section/items"),
            api.get(anna, "/api/v1/collections/$palette/items?outsideSections=true"),
            api.post(anna, sections(palette), """{"name":"Mine"}"""),
            api.put(anna, section, """{"name":"Mine"}"""),
            api.mockDelete(anna, section),
            api.post(anna, "$section/restore", ""),
            move(palette, null, a, user = anna),
        ).forEach {
            it.andExpect {
                status { isNotFound() }
                jsonPath("$.code") { value("content.collection-not-found") }
            }
        }
        // Mark's section with Anna's own collection and image.
        listOf(
            move(own, leaves, annas, user = anna),
            api.upload(anna, "y", collectionId = own, sectionId = leaves),
            api.get(anna, "/api/v1/items/$annas?in=section&collectionId=$own&sectionId=$leaves"),
        ).forEach {
            it.andExpect { jsonPath("$.code") { value("content.section-not-found") } }
        }
        // Mark's image in Anna's own collection is skipped: it is not in it.
        createSection(own, "Lighting", user = anna).let { lighting ->
            api.read(move(own, lighting, a, user = anna))["items"].size() shouldBe 0
        }
        cards(palette).single()["name"].asString() shouldBe "Leaves"
        sectionItems(palette, leaves) shouldContainExactly listOf(a)
    }
}

/** Left out of the answer, or `null`. */
private fun JsonNode?.absent(): Boolean = this == null || isNull || isMissingNode
