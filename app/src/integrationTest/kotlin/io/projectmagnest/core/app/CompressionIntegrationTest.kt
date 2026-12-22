package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Random
import javax.imageio.ImageIO
import javax.sql.DataSource

/**
 * Compression settings and compressing saved images across users, content and storage (with libvips), over real HTTP,
 * every JSON answer checked against the contract (CORE-IMG-14 to 16, CORE-COMP-1 to 5).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
class CompressionIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
) {
    private lateinit var robin: ApiClient

    @BeforeEach
    fun signedInAdmin() {
        dataSource.resetToFreshInstallation()
        robin = ApiClient(port)
        robin.post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
    }

    /** Noise, so that the PNG is large and compressing really makes it smaller. */
    private fun photo(
        width: Int = 1600,
        height: Int = 1200,
        seed: Long = 1,
    ): ByteArray {
        val random = Random(seed)
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, random.nextInt(0x1000000))
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun Reply.json(path: String): Any? = JsonPath.read(body, path)

    /**
     * Originals saved in the last 10 minutes are kept a little while after compressing, in case an upload of the
     * same file is just pointing to it; these images were saved earlier.
     */
    private fun savedEarlier() {
        dataSource.connection.use { connection ->
            connection.createStatement().use {
                it.execute("UPDATE storage.stored_file SET claimed_at = claimed_at - INTERVAL '1 hour'")
            }
        }
    }

    private fun Reply.long(path: String): Long = (json(path) as Number).toLong()

    @Test
    @Tag("CORE-IMG-14")
    @Tag("CORE-IMG-15")
    @Tag("CORE-IMG-16")
    fun `settings are chosen per user, new accounts start with the admin's default, and originals can be turned off`() {
        robin.get("/api/v1/users/me/image-settings").run {
            shouldMatchContract("/api/v1/users/me/image-settings", Request.Method.GET)
            body shouldBe """{"maxSide":1024,"quality":95,"alwaysCompress":false}"""
        }
        robin.put("/api/v1/users/me/image-settings", """{"maxSide":1280,"quality":90}""").run {
            status shouldBe 200
            shouldMatchContract("/api/v1/users/me/image-settings", Request.Method.PUT)
        }
        robin.put("/api/v1/users/me/image-settings", """{"maxSide":2000,"quality":90}""").run {
            status shouldBe 422
            body shouldContain "users.image-settings-invalid"
            shouldMatchContract("/api/v1/users/me/image-settings", Request.Method.PUT)
        }
        robin
            .put(
                "/api/v1/admin/image-settings",
                """{"defaultMaxSide":1080,"defaultQuality":100,"alwaysCompress":true}""",
            ).run {
                status shouldBe 200
                shouldMatchContract("/api/v1/admin/image-settings", Request.Method.PUT)
            }
        robin
            .get(
                "/api/v1/admin/image-settings",
            ).shouldMatchContract("/api/v1/admin/image-settings", Request.Method.GET)

        // A new member starts with the admin's default; the admin keeps their own.
        val token =
            JsonPath
                .read<String>(
                    robin.post("/api/v1/admin/invitations", "").body,
                    "$.path",
                ).removePrefix("/join/")
        val mark = ApiClient(port)
        mark
            .post(
                "/api/v1/auth/join",
                """{"token":"$token","username":"mark","displayName":"Mark","password":"pw","email":"mark@example.com"}""",
            ).status shouldBe 201
        mark.get("/api/v1/users/me/image-settings").body shouldBe
            """{"maxSide":1080,"quality":100,"alwaysCompress":true}"""
        mark.get("/api/v1/admin/image-settings").status shouldBe 403

        // While originals are off, an image sent as the original is compressed with the user's own size.
        robin.get("/api/v1/images/save-options").run {
            shouldMatchContract("/api/v1/images/save-options", Request.Method.GET)
            json("$.originalsAllowed") shouldBe false
            json("$.compression.maxSide") shouldBe 1280
        }
        robin.upload("/api/v1/images?mode=original", photo()).run {
            status shouldBe 201
            shouldMatchContract("/api/v1/images", Request.Method.POST)
            json("$.storedAs") shouldBe "compressed"
            json("$.item.width") shouldBe 1280
            json("$.item.format") shouldBe "webp"
        }
    }

    @Test
    @Tag("CORE-COMP-1")
    @Tag("CORE-COMP-2")
    @Tag("CORE-COMP-3")
    @Tag("CORE-COMP-5")
    fun `an original is suggested, compressed with the user's settings, still found as a duplicate and its space freed`() {
        val original = photo()
        val saved = robin.upload("/api/v1/images?mode=original&fileName=noise.png", original)
        val id = saved.json("$.item.id") as String
        saved.json("$.storedAs") shouldBe "original"
        robin.get("/api/v1/items/$id").run {
            shouldMatchContract("/api/v1/items/$id", Request.Method.GET)
            json("$.storage.storedAs") shouldBe "original"
            json("$.storage.suggestCompress") shouldBe true
        }
        val before = robin.get("/api/v1/admin/users").long("$.items[0].storageBytes")
        savedEarlier()

        robin.post("/api/v1/items/compression-estimate", """{"itemIds":["$id"]}""").run {
            status shouldBe 200
            shouldMatchContract("/api/v1/items/compression-estimate", Request.Method.POST)
            json("$.toCompress") shouldBe 1
            long("$.estimatedFreedBytes") shouldBeGreaterThan 0
        }
        val compressed = robin.post("/api/v1/items/$id/compression", "")
        compressed.status shouldBe 200
        compressed.shouldMatchContract("/api/v1/items/$id/compression", Request.Method.POST)
        compressed.long("$.freedBytes") shouldBeGreaterThan 0
        robin.get("/api/v1/items/$id").run {
            json("$.fileName") shouldBe "noise.png"
            json("$.image.format") shouldBe "webp"
            json("$.image.width") shouldBe 1024
            json("$.storage.storedAs") shouldBe "compressed"
            json("$.storage.maxSide") shouldBe 1024
            json("$.storage.quality") shouldBe 95
            json("$.storage.originalWidth") shouldBe 1600
            (json("$.storage.originalSize") as Number).toLong() shouldBe original.size.toLong()
        }
        robin
            .get("/api/v1/items/$id/file")
            .headers.contentType
            .toString() shouldBe "image/webp"
        before shouldBeGreaterThan robin.get("/api/v1/admin/users").long("$.items[0].storageBytes")

        robin.upload("/api/v1/images?mode=original", original).run {
            status shouldBe 200
            json("$.duplicateOf.itemId") shouldBe id
        }
        robin.post("/api/v1/items/$id/compression", "").run {
            status shouldBe 409
            shouldMatchContract("/api/v1/items/$id/compression", Request.Method.POST)
            body shouldContain "content.image-already-compressed"
        }
        robin.put("/api/v1/items/$id/keep-original", "").status shouldBe 204
    }

    @Test
    @Tag("CORE-COMP-4")
    fun `several images are compressed in the background and summed up once`() {
        val ids =
            (1L..3L).map { seed ->
                robin.upload("/api/v1/images?mode=original", photo(800, 600, seed)).json("$.item.id") as String
            }
        val packed = robin.upload("/api/v1/images?mode=compressed", photo(800, 600, 9)).json("$.item.id") as String
        val all = (ids + packed).joinToString(",") { "\"$it\"" }
        savedEarlier()

        val started = robin.post("/api/v1/compression-runs", """{"itemIds":[$all]}""")
        started.status shouldBe 202
        started.shouldMatchContract("/api/v1/compression-runs", Request.Method.POST)
        val runId = started.json("$.id") as String

        var run = robin.get("/api/v1/compression-runs/$runId")
        repeat(100) {
            if (run.json("$.state") == "finished") return@repeat
            Thread.sleep(100)
            run = robin.get("/api/v1/compression-runs/$runId")
        }
        run.shouldMatchContract("/api/v1/compression-runs/$runId", Request.Method.GET)
        run.json("$.state") shouldBe "finished"
        run.json("$.total") shouldBe 4
        run.json("$.compressed") shouldBe 3
        run.json("$.skipped") shouldBe 1
        run.json("$.failed") shouldBe 0
        run.long("$.freedBytes") shouldBeGreaterThan 0

        robin.get("/api/v1/compression-runs").run {
            shouldMatchContract("/api/v1/compression-runs", Request.Method.GET)
            json("$.items[0].id") shouldBe runId
        }
        robin.post("/api/v1/compression-runs/$runId/seen", "").status shouldBe 204
        robin.get("/api/v1/compression-runs").json("$.items.length()") shouldBe 0
    }
}
