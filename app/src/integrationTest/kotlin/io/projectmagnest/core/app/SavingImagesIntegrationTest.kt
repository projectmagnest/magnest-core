package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.sql.DataSource

/**
 * Saving images across content, storage (with libvips) and users, over real HTTP, every JSON answer checked against
 * the contract: upload → duplicate → library → collection → item view → files → download → trash.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
class SavingImagesIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
) {
    private lateinit var robin: ApiClient

    @BeforeEach
    fun signedInUser() {
        dataSource.resetToFreshInstallation()
        robin = ApiClient(port)
        robin.post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
    }

    private fun png(
        color: Color,
        width: Int = 300,
        height: Int = 200,
    ): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            this.color = color
            fillRect(0, 0, width, height)
            dispose()
        }
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun Reply.json(path: String): Any? = JsonPath.read(body, path)

    @Test
    @Tag("CORE-IMG-1")
    @Tag("CORE-IMG-7")
    @Tag("CORE-LIB-1")
    @Tag("CORE-COL-4")
    @Tag("CORE-ITEM-1")
    @Tag("CORE-ITEM-6")
    @Tag("CORE-ITEM-7")
    fun `an image is saved, found as a duplicate, sorted into a collection, shown, downloaded and trashed`() {
        val image = png(Color.ORANGE)
        val saved = robin.upload("/api/v1/images?mode=original&fileName=sunset.png", image)
        saved.status shouldBe 201
        saved.shouldMatchContract("/api/v1/images", Request.Method.POST)
        val id = saved.json("$.item.id") as String
        saved.json("$.item.width") shouldBe 300
        saved.json("$.item.format") shouldBe "png"

        val again = robin.upload("/api/v1/images?mode=compressed", image)
        again.status shouldBe 200
        again.shouldMatchContract("/api/v1/images", Request.Method.POST)
        again.json("$.duplicateOf.itemId") shouldBe id

        val collection = robin.post("/api/v1/collections", """{"name":"Evenings"}""")
        collection.status shouldBe 201
        collection.shouldMatchContract("/api/v1/collections", Request.Method.POST)
        val collectionId = collection.json("$.id") as String
        robin.post("/api/v1/collections/$collectionId/items", """{"items":[{"itemId":"$id"}]}""").status shouldBe 204
        robin.get("/api/v1/collections").run {
            shouldMatchContract("/api/v1/collections", Request.Method.GET)
            json("$.items[0].imageCount") shouldBe 1
            json("$.items[0].newestImages[0].id") shouldBe id
        }
        robin.get("/api/v1/collections/$collectionId/items").run {
            shouldMatchContract("/api/v1/collections/$collectionId/items", Request.Method.GET)
            (json("$.items[*].id") as List<*>) shouldContainExactly listOf(id)
        }
        robin.get("/api/v1/library/items").run {
            shouldMatchContract("/api/v1/library/items", Request.Method.GET)
            (json("$.items[*].id") as List<*>) shouldContainExactly listOf(id)
        }
        robin.get("/api/v1/library/counts").run {
            shouldMatchContract("/api/v1/library/counts", Request.Method.GET)
            body shouldBe """{"images":1,"unsorted":0}"""
        }

        robin.put("/api/v1/items/$id/details", """{"title":"Orange evening","description":null}""").run {
            status shouldBe 200
            shouldMatchContract("/api/v1/items/$id/details", Request.Method.PUT)
        }
        robin.get("/api/v1/items/$id?in=collection&collectionId=$collectionId").run {
            shouldMatchContract("/api/v1/items/$id", Request.Method.GET)
            json("$.fileName") shouldBe "sunset.png"
            json("$.collections[0].name") shouldBe "Evenings"
        }

        robin.get("/api/v1/items/$id/file").run {
            status shouldBe 200
            headers.contentType.toString() shouldBe "image/png"
            bytes.toList() shouldBe image.toList()
            headers.cacheControl shouldContain "immutable"
        }
        robin.get("/api/v1/items/$id/preview/small").run {
            status shouldBe 200
            headers.contentType.toString() shouldBe "image/webp"
            String(bytes.copyOfRange(0, 4)) shouldBe "RIFF"
        }
        robin.get("/api/v1/items/$id/download?format=jpeg").run {
            status shouldBe 200
            headers.contentType.toString() shouldBe "image/jpeg"
            headers.getFirst("Content-Disposition")!! shouldStartWith "attachment; filename=\"Orange evening.jpg\""
            ImageIO.read(bytes.inputStream()).width shouldBe 300
        }

        robin.post("/api/v1/items/trash", """{"itemIds":["$id"]}""").status shouldBe 204
        robin.get("/api/v1/library/items").json("$.items.length()") shouldBe 0
        robin.get("/api/v1/items/$id").run {
            status shouldBe 404
            shouldMatchContract("/api/v1/items/$id", Request.Method.GET)
            body shouldContain "content.item-not-found"
        }
    }

    @Test
    @Tag("CORE-IMG-3")
    @Tag("CORE-IMG-4")
    fun `the save mode is remembered, compressed images are WebP and files that are no images are refused`() {
        // New accounts start with "Compressed" (CORE-IMG-3, 14).
        robin.get("/api/v1/users/me/profile").json("$.imageSaveMode") shouldBe "compressed"
        robin.put("/api/v1/users/me/image-save-mode", """{"imageSaveMode":"original"}""").run {
            status shouldBe 200
            shouldMatchContract("/api/v1/users/me/image-save-mode", Request.Method.PUT)
        }
        robin.get("/api/v1/users/me/profile").json("$.imageSaveMode") shouldBe "original"

        val big = robin.upload("/api/v1/images?mode=compressed", png(Color.BLUE, 3000, 1500))
        big.status shouldBe 201
        big.json("$.item.format") shouldBe "webp"
        big.json("$.item.width") shouldBe 1024
        big.json("$.storedAs") shouldBe "compressed"

        robin.upload("/api/v1/images?mode=original", "<svg xmlns='http://www.w3.org/2000/svg'/>".toByteArray()).run {
            status shouldBe 422
            shouldMatchContract("/api/v1/images", Request.Method.POST)
            body shouldContain "storage.image-unsupported"
        }
    }

    @Test
    @Tag("CORE-IMG-11")
    @Tag("CORE-IMG-13")
    fun `admins see the free disk space and how much each user's files take`() {
        robin.get("/api/v1/images/disk-space").run {
            status shouldBe 200
            shouldMatchContract("/api/v1/images/disk-space", Request.Method.GET)
            json("$.state") shouldBe "ok"
            (json("$.totalBytes") as Number).toLong() shouldBeGreaterThan 0
        }
        val image = png(Color.GREEN)
        robin.upload("/api/v1/images?mode=original", image).status shouldBe 201
        robin.upload("/api/v1/images?mode=original&duplicates=save", image).status shouldBe 201

        robin.get("/api/v1/admin/users").run {
            status shouldBe 200
            (json("$.items[0].storageBytes") as Number).toLong() shouldBe image.size.toLong()
        }
    }
}
