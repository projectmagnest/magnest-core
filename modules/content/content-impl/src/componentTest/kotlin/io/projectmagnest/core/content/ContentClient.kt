package io.projectmagnest.core.content

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.stereotype.Component
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.util.UUID

/** Calls content's endpoints as a user, for component tests. */
@Component
class ContentClient(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val json: ObjectMapper,
) {
    fun upload(
        user: UUID,
        bytes: String,
        mode: String = "original",
        collectionId: UUID? = null,
        duplicates: String? = null,
        fileName: String? = null,
        sourceUrl: String? = null,
        screenshot: Boolean? = null,
        idempotencyKey: String? = null,
        screenshotApp: String? = null,
        sectionId: UUID? = null,
    ): ResultActionsDsl =
        mockMvc.post("/api/v1/images") {
            with(signedInAs(user))
            with(csrf())
            param("mode", mode)
            collectionId?.let { param("collectionId", it.toString()) }
            sectionId?.let { param("sectionId", it.toString()) }
            duplicates?.let { param("duplicates", it) }
            fileName?.let { param("fileName", it) }
            sourceUrl?.let { param("sourceUrl", it) }
            screenshot?.let { param("screenshot", it.toString()) }
            screenshotApp?.let { param("screenshotApp", it) }
            idempotencyKey?.let { header("Idempotency-Key", it) }
            contentType = MediaType.APPLICATION_OCTET_STREAM
            content = bytes.toByteArray()
        }

    /** Uploads and answers the new item's id. */
    fun save(
        user: UUID,
        bytes: String,
        collectionId: UUID? = null,
    ): UUID = UUID.fromString(read(upload(user, bytes, collectionId = collectionId))["item"]["id"].asString())

    fun getJson(
        user: UUID,
        path: String,
    ): JsonNode = read(get(user, path))

    fun get(
        user: UUID,
        path: String,
        admin: Boolean = false,
    ): ResultActionsDsl = mockMvc.get(path) { with(signedInAs(user, admin)) }

    fun post(
        user: UUID,
        path: String,
        body: String,
    ): ResultActionsDsl =
        mockMvc.post(path) {
            with(signedInAs(user))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = body
        }

    fun put(
        user: UUID,
        path: String,
        body: String,
    ): ResultActionsDsl =
        mockMvc.put(path) {
            with(signedInAs(user))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = body
        }

    fun mockDelete(
        user: UUID,
        path: String,
    ): ResultActionsDsl =
        mockMvc.delete(path) {
            with(signedInAs(user))
            with(csrf())
        }

    fun createCollection(
        user: UUID,
        name: String,
    ): UUID = UUID.fromString(read(post(user, "/api/v1/collections", """{"name":"$name"}"""))["id"].asString())

    /** Every id of a paged list, walking it with [limit] per part; [idOf] finds the id in an entry. */
    fun walk(
        user: UUID,
        path: String,
        limit: Int = 2,
        idOf: (JsonNode) -> JsonNode = { it["id"] },
    ): List<UUID> {
        val ids = mutableListOf<UUID>()
        var after: String? = null
        do {
            val page = getJson(user, "$path?limit=$limit" + (after?.let { "&after=$it" } ?: ""))
            page["items"].elementsList().forEach { ids += UUID.fromString(idOf(it).asString()) }
            after = page["nextCursor"]?.takeUnless { it.isNull }?.asString()
        } while (after != null)
        return ids
    }

    /** Every image id of the user's trash (entries hold their image). */
    fun walkTrashedImages(
        user: UUID,
        limit: Int = 2,
    ): List<UUID> = walk(user, "/api/v1/trash/items", limit) { it["image"]["id"] }

    fun read(result: ResultActionsDsl): JsonNode = json.readTree(result.andReturn().response.contentAsString)
}

fun ids(vararg ids: UUID) = """{"itemIds":[${ids.joinToString(",") { "\"$it\"" }}]}"""

/** The elements of a JSON array (Jackson 3's `JsonNode` is no Kotlin `Iterable` of its elements). */
fun JsonNode.elementsList(): List<JsonNode> = (0 until size()).map { get(it) }

/** The ids of a JSON array of objects with `id`. */
fun JsonNode.idList(): List<UUID> = elementsList().map { UUID.fromString(it["id"].asString()) }
