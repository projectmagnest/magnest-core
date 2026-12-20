package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import javax.imageio.ImageIO
import javax.sql.DataSource

/**
 * The trash across content and storage (with libvips), over real HTTP, every answer checked against the contract:
 * move → list → look at → restore → move again → delete forever (the file leaves the media folder) → empty trash.
 * The server keeps things for 14 days here (`magnest.trash.days`).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home", "magnest.trash.days=14"],
)
@Import(PostgresTestcontainerConfiguration::class)
class TrashIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
    @Value("\${magnest.storage.media-dir}") private val mediaDir: Path,
) {
    private lateinit var robin: ApiClient

    @BeforeEach
    fun signedInUser() {
        dataSource.resetToFreshInstallation()
        robin = ApiClient(port)
        robin.post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
    }

    private fun png(color: Color): ByteArray {
        val image = BufferedImage(120, 80, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            this.color = color
            fillRect(0, 0, 120, 80)
            dispose()
        }
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun Reply.json(path: String): Any? = JsonPath.read(body, path)

    private fun save(color: Color): String =
        robin.upload("/api/v1/images?mode=original", png(color)).json("$.item.id") as String

    /** The stored file in the media folder (`files/<2>/<2>/<id>`). */
    private fun stored(file: UUID): Path {
        val id = file.toString()
        return mediaDir
            .resolve("files")
            .resolve(id.take(2))
            .resolve(id.substring(2, 4))
            .resolve(id)
    }

    private fun fileOf(item: String): UUID =
        dataSource.connection.use { connection ->
            connection.prepareStatement("SELECT file_id FROM content.image_item WHERE item_id = ?").use {
                it.setObject(1, UUID.fromString(item))
                it.executeQuery().use { rows ->
                    rows.next()
                    rows.getObject(1, UUID::class.java)
                }
            }
        }

    /** As if the file had been saved two hours ago: a release then removes it at once. */
    private fun savedTwoHoursAgo(file: UUID) {
        dataSource.connection.use { connection ->
            connection
                .prepareStatement("UPDATE storage.stored_file SET claimed_at = now() - interval '2 hours' WHERE id = ?")
                .use {
                    it.setObject(1, file)
                    it.executeUpdate() shouldBe 1
                }
        }
    }

    @Test
    @Tag("CORE-TRASH-2")
    @Tag("CORE-TRASH-3")
    @Tag("CORE-TRASH-4")
    @Tag("CORE-TRASH-6")
    fun `images and collections go through the trash and are deleted forever with their files`() {
        val collectionId = robin.post("/api/v1/collections", """{"name":"Evenings"}""").json("$.id") as String
        val kept = save(Color.ORANGE)
        val gone = save(Color.BLUE)
        robin.post("/api/v1/collections/$collectionId/items", """{"items":[{"itemId":"$kept"}]}""").status shouldBe 204

        robin.post("/api/v1/items/trash", """{"itemIds":["$kept","$gone"]}""").status shouldBe 204
        robin.delete("/api/v1/collections/$collectionId").status shouldBe 204

        robin.get("/api/v1/trash").run {
            shouldMatchContract("/api/v1/trash", Request.Method.GET)
            body shouldBe """{"days":14,"images":2,"collections":1}"""
        }
        robin.get("/api/v1/trash/items?limit=1").run {
            shouldMatchContract("/api/v1/trash/items", Request.Method.GET)
            json("$.items.length()") shouldBe 1
            json("$.nextCursor").shouldNotBeNull()
        }
        robin.get("/api/v1/trash/collections").run {
            shouldMatchContract("/api/v1/trash/collections", Request.Method.GET)
            json("$.items[0].name") shouldBe "Evenings"
            json("$.items[0].imageCount") shouldBe 0
        }
        robin.get("/api/v1/trash/items/$kept").run {
            shouldMatchContract("/api/v1/trash/items/$kept", Request.Method.GET)
            json("$.image.width") shouldBe 120
            json("$.collections.length()") shouldBe 0
        }
        robin.get("/api/v1/trash/items/$kept/preview/small").run {
            status shouldBe 200
            headers.contentType.toString() shouldBe "image/webp"
        }

        robin.post("/api/v1/collections/$collectionId/restore", "").run {
            status shouldBe 200
            shouldMatchContract("/api/v1/collections/$collectionId/restore", Request.Method.POST)
        }
        robin.post("/api/v1/items/restore", """{"itemIds":["$kept"]}""").status shouldBe 204
        robin.get("/api/v1/items/$kept").json("$.collections[0].name") shouldBe "Evenings"

        val file = fileOf(gone)
        savedTwoHoursAgo(file)
        Files.exists(stored(file)) shouldBe true
        robin.post("/api/v1/trash/items/deletion", """{"itemIds":["$gone"]}""").status shouldBe 204
        Files.exists(stored(file)) shouldBe false
        robin.get("/api/v1/trash/items/$gone").run {
            status shouldBe 404
            shouldMatchContract("/api/v1/trash/items/$gone", Request.Method.GET)
            body shouldContain "content.item-not-found"
        }

        val keptFile = fileOf(kept)
        robin.delete("/api/v1/collections/$collectionId").status shouldBe 204
        robin.post("/api/v1/trash/emptying", "").status shouldBe 204
        robin.get("/api/v1/trash").body shouldBe """{"days":14,"images":0,"collections":0}"""
        robin.delete("/api/v1/trash/collections/$collectionId").run {
            status shouldBe 404
            shouldMatchContract("/api/v1/trash/collections/$collectionId", Request.Method.DELETE)
        }
        Files.exists(stored(keptFile)) shouldBe true
    }
}
