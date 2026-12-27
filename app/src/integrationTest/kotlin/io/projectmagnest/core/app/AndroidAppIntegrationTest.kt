package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.auth.api.AppTokenEndpoint
import io.projectmagnest.core.auth.api.AppTokenEndpoints
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import io.swagger.v3.parser.OpenAPIV3Parser
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.web.client.RestClient
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Random
import java.util.UUID
import javax.imageio.ImageIO
import javax.sql.DataSource

/**
 * The Android app over real HTTP, every JSON answer checked against the contract (CORE-AUTH-13): connect through the
 * connect page with PKCE, browse, look at previews and files, edit, sort, compress, trash and restore, then sign out.
 * Also: a member's token never reaches another member's content, admin and account features stay closed also for an
 * admin's token, and the browser extension keeps its two permissions.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
@Tag("CORE-AUTH-13")
class AndroidAppIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
    @Autowired private val singleEndpoints: List<AppTokenEndpoint>,
    @Autowired private val endpointGroups: List<AppTokenEndpoints>,
) {
    private lateinit var robin: ApiClient
    private val phone = RestClient.create("http://localhost:$port")
    private val base64Url = Base64.getUrlEncoder().withoutPadding()

    @BeforeEach
    fun signedInAdmin() {
        dataSource.resetToFreshInstallation()
        robin = ApiClient(port)
        robin.post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
    }

    @Test
    @Tag("MOB-CONN-1")
    @Tag("MOB-CONN-9")
    @Tag("MOB-CONN-10")
    @Tag("MOB-IMG-1")
    @Tag("MOB-IMG-2")
    @Tag("MOB-IMG-4")
    @Tag("MOB-LIB-2")
    @Tag("MOB-LIB-5")
    @Tag("MOB-LIB-6")
    @Tag("MOB-LIB-7")
    @Tag("MOB-LIB-9")
    @Tag("MOB-LIB-10")
    @Tag("MOB-LIB-11")
    @Tag("MOB-LIB-12")
    fun `the Android app connects, browses, edits, trashes and restores, and signs itself out`() {
        // Connect: the page names the app and its permissions, the app gets a token with them.
        val connected = connect(robin, ANDROID_REQUEST)
        connected.json("$.scopes") shouldBe listOf("images:write", "library:read", "library:write")
        connected.json("$.user.username") shouldBe "robin"
        val token = connected.json("$.accessToken") as String
        call(HttpMethod.GET, "/api/v1/auth/token", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/auth/token", Request.Method.GET)
            json("$.appName") shouldBe "Magnest for Android"
        }

        // Save from the share menu: a screenshot from Instagram into a new collection, and a photo.
        val collectionId =
            call(HttpMethod.POST, "/api/v1/collections", token, json = """{"name":"Mountains"}""").run {
                status shouldBe 201
                json("$.id") as String
            }
        call(HttpMethod.GET, "/api/v1/collection-names", token).json("$[*].name") shouldBe listOf("Mountains")
        val shot =
            save(token, "mode=compressed&collectionId=$collectionId&screenshot=true&screenshotApp=Instagram", Color.RED)
        val photo = save(token, "mode=original", Color.BLUE)

        // The library: newest first, with previews and the file.
        call(HttpMethod.GET, "/api/v1/library/items?limit=50", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/library/items", Request.Method.GET)
            json("$.items[*].id") shouldBe listOf(photo, shot)
        }
        call(HttpMethod.GET, "/api/v1/library/counts", token).json("$.images") shouldBe 2
        call(HttpMethod.GET, "/api/v1/library/unsorted/items", token).json("$.items[*].id") shouldBe listOf(photo)
        call(HttpMethod.GET, "/api/v1/items/$photo/preview/small", token).run {
            status shouldBe 200
            headers.contentType.toString() shouldBe "image/webp"
            headers.cacheControl shouldContain "private"
        }
        call(HttpMethod.GET, "/api/v1/items/$photo/file", token).run {
            status shouldBe 200
            bytes.size shouldBe png(Color.BLUE).size
        }
        call(HttpMethod.GET, "/api/v1/items/$photo/download?format=jpeg", token).run {
            status shouldBe 200
            headers.contentDisposition.isAttachment shouldBe true
        }

        // Collections: the list and one collection with its images.
        call(HttpMethod.GET, "/api/v1/collections", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/collections", Request.Method.GET)
        }
        call(HttpMethod.GET, "/api/v1/collections/$collectionId", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/collections/$collectionId", Request.Method.GET)
        }
        call(HttpMethod.GET, "/api/v1/collections/$collectionId/items", token).json("$.items[*].id") shouldBe
            listOf(shot)

        // The item view: where it is in the grid, and the screenshot's app.
        call(HttpMethod.GET, "/api/v1/items/$shot?in=library", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/items/$shot", Request.Method.GET)
            json("$.screenshot") shouldBe true
            json("$.screenshotApp") shouldBe "Instagram"
            json("$.position") shouldBe 2
            json("$.count") shouldBe 2
            json("$.previousId") shouldBe photo
        }

        // Edit: title, description and collections.
        call(HttpMethod.PUT, "/api/v1/items/$photo/details", token, json = """{"title":"Peak","description":null}""")
            .run {
                status shouldBe 200
                shouldMatchContract("/api/v1/items/$photo/details", Request.Method.PUT)
            }
        call(
            HttpMethod.POST,
            "/api/v1/collections/$collectionId/items",
            token,
            json = """{"items":[{"itemId":"$photo"}]}""",
        ).status shouldBe 204
        call(HttpMethod.POST, "/api/v1/collections/$collectionId/items/removal", token, json = ids(shot))
            .status shouldBe 200
        call(
            HttpMethod.PUT,
            "/api/v1/collections/$collectionId",
            token,
            json = """{"name":"Alps","description":"Snow"}""",
        ).status shouldBe 200
        call(HttpMethod.GET, "/api/v1/items/$photo", token).run {
            json("$.image.title") shouldBe "Peak"
            json("$.collections[*].name") shouldBe listOf("Alps")
        }

        // Compress one image.
        call(HttpMethod.POST, "/api/v1/items/compression-estimate", token, json = ids(photo)).status shouldBe 200
        call(HttpMethod.POST, "/api/v1/items/$photo/compression", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/items/$photo/compression", Request.Method.POST)
        }

        // Move to the trash with "Undo": how many collections it was in, then restore.
        call(HttpMethod.POST, "/api/v1/items/collection-count", token, json = ids(photo)).status shouldBe 200
        call(HttpMethod.POST, "/api/v1/items/trash", token, json = ids(photo)).status shouldBe 204
        call(HttpMethod.GET, "/api/v1/items/$photo", token).status shouldBe 404
        call(HttpMethod.GET, "/api/v1/trash", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/trash", Request.Method.GET)
        }
        call(HttpMethod.GET, "/api/v1/trash/items", token).json("$.items[*].image.id") shouldBe listOf(photo)
        call(HttpMethod.GET, "/api/v1/trash/items/$photo", token).status shouldBe 200
        call(HttpMethod.GET, "/api/v1/trash/items/$photo/preview/small", token).status shouldBe 200
        call(HttpMethod.POST, "/api/v1/items/restore", token, json = ids(photo)).status shouldBe 204
        call(HttpMethod.GET, "/api/v1/items/$photo", token).json("$.collections[*].name") shouldBe listOf("Alps")

        // A collection to the trash and back, then delete forever and empty the trash.
        call(HttpMethod.DELETE, "/api/v1/collections/$collectionId", token).status shouldBe 204
        call(HttpMethod.GET, "/api/v1/trash/collections", token).status shouldBe 200
        call(HttpMethod.POST, "/api/v1/collections/$collectionId/restore", token).status shouldBe 200
        call(HttpMethod.POST, "/api/v1/items/trash", token, json = ids(shot)).status shouldBe 204
        call(HttpMethod.POST, "/api/v1/trash/items/deletion", token, json = ids(shot)).status shouldBe 204
        call(HttpMethod.GET, "/api/v1/trash/items/$shot", token).status shouldBe 404
        call(HttpMethod.POST, "/api/v1/trash/emptying", token).status shouldBe 204

        // Devices names the app; then it signs itself out and its token stops working.
        robin.get("/api/v1/auth/devices").json("$[?(@.kind == 'app')].appName") shouldBe listOf("Magnest for Android")
        call(HttpMethod.DELETE, "/api/v1/auth/token", token).status shouldBe 204
        call(HttpMethod.GET, "/api/v1/library/items", token).run {
            status shouldBe 401
            json("$.code") shouldBe "auth.token-invalid"
        }
    }

    @Test
    @Tag("MOB-LIB-14")
    @Tag("CORE-SEC-9")
    fun `the Android app sorts a collection into sections and saves straight into one`() {
        // given: a collection with two images, through the app's token
        val token = connect(robin, ANDROID_REQUEST).json("$.accessToken") as String
        val collection =
            call(HttpMethod.POST, "/api/v1/collections", token, json = """{"name":"Portraits"}""").json("$.id")
        val section =
            call(HttpMethod.POST, "/api/v1/collections/$collection/sections", token, json = """{"name":"Lighting"}""")
                .run {
                    status shouldBe 201
                    shouldMatchContract("/api/v1/collections/$collection/sections", Request.Method.POST)
                    json("$.id") as String
                }
        val first = save(token, "mode=original&collectionId=$collection", Color.RED)
        val second = save(token, "mode=original&collectionId=$collection&sectionId=$section", Color.BLUE)

        // when: the first one is moved into the section too, and back with "Undo"
        call(
            HttpMethod.POST,
            "/api/v1/collections/$collection/item-sections",
            token,
            json = """{"items":[{"itemId":"$first","sectionId":"$section"}]}""",
        ).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/collections/$collection/item-sections", Request.Method.POST)
        }

        // then: cards, the section's grid, the rest and the item view's chip all agree
        call(HttpMethod.GET, "/api/v1/collections/$collection/sections", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/collections/$collection/sections", Request.Method.GET)
            json("$.items[0].imageCount") shouldBe 2
        }
        call(HttpMethod.GET, "/api/v1/collections/$collection/sections/$section", token).status shouldBe 200
        call(HttpMethod.GET, "/api/v1/collections/$collection/sections/$section/items", token)
            .json("$.items[*].id") shouldBe listOf(second, first)
        call(HttpMethod.GET, "/api/v1/collections/$collection/items?outsideSections=true", token)
            .json("$.items[*].id") shouldBe emptyList<String>()
        call(HttpMethod.GET, "/api/v1/collections/$collection/items", token).json("$.items[*].id") shouldBe
            listOf(second, first)
        call(HttpMethod.GET, "/api/v1/items/$first?in=section&collectionId=$collection&sectionId=$section", token)
            .run {
                shouldMatchContract("/api/v1/items/$first", Request.Method.GET)
                json("$.collections[0].section.name") shouldBe "Lighting"
                json("$.count") shouldBe 2
            }

        // and: rename, delete with "Undo"
        call(
            HttpMethod.PUT,
            "/api/v1/collections/$collection/sections/$section",
            token,
            json = """{"name":"Light"}""",
        ).status shouldBe 200
        call(HttpMethod.DELETE, "/api/v1/collections/$collection/sections/$section", token).run {
            status shouldBe 200
            json("$.imagesMovedBack") shouldBe 2
        }
        call(HttpMethod.POST, "/api/v1/collections/$collection/sections/$section/restore", token).run {
            status shouldBe 200
            json("$.imageCount") shouldBe 2
        }
    }

    @Test
    @Tag("MOB-LIB-15")
    @Tag("CORE-HID-1")
    @Tag("CORE-HID-6")
    fun `the Android app hides a collection, and moves it to the trash with its images and back`() {
        // given: an image only in "Memes" and one in no collection, through the app's token
        val token = connect(robin, ANDROID_REQUEST).json("$.accessToken") as String
        val memes = call(HttpMethod.POST, "/api/v1/collections", token, json = """{"name":"Memes"}""").json("$.id")
        val meme = save(token, "mode=original&collectionId=$memes", Color.RED)
        val loose = save(token, "mode=original", Color.BLUE)

        // when: it is hidden
        call(HttpMethod.PUT, "/api/v1/collections/$memes/hidden", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/collections/$memes/hidden", Request.Method.PUT)
            json("$.images") shouldBe 1
        }

        // then: the server leaves it out of the library, and says which collection is hidden
        call(HttpMethod.GET, "/api/v1/library/items", token).json("$.items[*].id") shouldBe listOf(loose)
        call(HttpMethod.GET, "/api/v1/library/counts", token).json("$.images") shouldBe 1
        call(HttpMethod.GET, "/api/v1/collections/$memes", token).json("$.hidden") shouldBe true

        // and: the question before the trash, the trash with its images, and "Undo"
        call(HttpMethod.GET, "/api/v1/collections/$memes/trash-check", token).run {
            shouldMatchContract("/api/v1/collections/$memes/trash-check", Request.Method.GET)
            json("$.imagesInNoOtherCollection") shouldBe 1
        }
        call(HttpMethod.DELETE, "/api/v1/collections/$memes?withImages=true", token).status shouldBe 204
        call(HttpMethod.GET, "/api/v1/trash/items", token).json("$.items[*].image.id") shouldBe listOf(meme)
        call(HttpMethod.POST, "/api/v1/collections/$memes/restore?withImages=true", token).json("$.hidden") shouldBe
            true
        call(HttpMethod.GET, "/api/v1/trash/items", token).json("$.items[*].image.id") shouldBe emptyList<String>()
        call(HttpMethod.DELETE, "/api/v1/collections/$memes/hidden", token).run {
            status shouldBe 200
            json("$.images") shouldBe 1
        }
    }

    @Test
    fun `one member's Android token can neither read nor change another member's content`() {
        // given: Robin's image in a collection, one in the trash, and Mark's own token
        val robinToken = connect(robin, ANDROID_REQUEST).json("$.accessToken") as String
        val collection =
            call(HttpMethod.POST, "/api/v1/collections", robinToken, json = """{"name":"Private"}""").json("$.id")
        val image = save(robinToken, "mode=original&collectionId=$collection", Color.GREEN)
        val trashed = save(robinToken, "mode=original", Color.ORANGE)
        call(HttpMethod.POST, "/api/v1/items/trash", robinToken, json = ids(trashed)).status shouldBe 204
        val mark = member("mark")
        val token = connect(mark, ANDROID_REQUEST).json("$.accessToken") as String

        // then: everything of Robin's is answered as if it did not exist
        listOf(
            HttpMethod.GET to "/api/v1/items/$image",
            HttpMethod.GET to "/api/v1/items/$image/file",
            HttpMethod.GET to "/api/v1/items/$image/preview/small",
            HttpMethod.GET to "/api/v1/items/$image/download",
            HttpMethod.GET to "/api/v1/collections/$collection",
            HttpMethod.GET to "/api/v1/collections/$collection/items",
            HttpMethod.GET to "/api/v1/trash/items/$trashed",
            HttpMethod.GET to "/api/v1/trash/items/$trashed/preview/small",
            HttpMethod.POST to "/api/v1/items/$image/compression",
            HttpMethod.DELETE to "/api/v1/collections/$collection",
            HttpMethod.POST to "/api/v1/collections/$collection/restore",
        ).forEach { (method, path) -> call(method, path, token).status shouldBe 404 }
        call(HttpMethod.PUT, "/api/v1/items/$image/details", token, json = """{"title":"Mine now"}""").status shouldBe
            404
        call(HttpMethod.PUT, "/api/v1/collections/$collection", token, json = """{"name":"Mine"}""").status shouldBe 404
        call(
            HttpMethod.POST,
            "/api/v1/collections/$collection/items",
            token,
            json = """{"items":[{"itemId":"$image"}]}""",
        ).status shouldBe 404
        // Several at once: the other member's ids are left alone.
        call(HttpMethod.POST, "/api/v1/items/trash", token, json = ids(image))
        call(HttpMethod.POST, "/api/v1/items/restore", token, json = ids(trashed))
        call(HttpMethod.POST, "/api/v1/trash/items/deletion", token, json = ids(trashed))
        call(HttpMethod.POST, "/api/v1/trash/emptying", token).status shouldBe 204
        call(HttpMethod.GET, "/api/v1/library/items", token).json("$.items").let { (it as List<*>).shouldBeEmpty() }
        call(HttpMethod.GET, "/api/v1/collection-names", token).json("$").let { (it as List<*>).shouldBeEmpty() }
        call(HttpMethod.GET, "/api/v1/trash/items", token).json("$.items").let { (it as List<*>).shouldBeEmpty() }

        // and Robin's content is unchanged
        call(HttpMethod.GET, "/api/v1/items/$image", robinToken).run {
            status shouldBe 200
            (json("$.image") as Map<*, *>)["title"] shouldBe null
            json("$.collections[*].name") shouldBe listOf("Private")
        }
        call(HttpMethod.GET, "/api/v1/trash/items", robinToken).json("$.items[*].image.id") shouldBe listOf(trashed)
    }

    @Test
    fun `admin features, the account and devices stay closed to an admin's Android token`() {
        val token = connect(robin, ANDROID_REQUEST).json("$.accessToken") as String
        listOf(
            HttpMethod.GET to "/api/v1/admin/users",
            HttpMethod.GET to "/api/v1/admin/image-settings",
            HttpMethod.POST to "/api/v1/admin/invitations",
            HttpMethod.GET to "/api/v1/admin/updates",
            HttpMethod.GET to "/api/v1/auth/devices",
            HttpMethod.POST to "/api/v1/auth/devices/sign-out-others",
            HttpMethod.GET to "/api/v1/auth/session",
            HttpMethod.POST to "/api/v1/auth/password",
            HttpMethod.GET to "/api/v1/auth/second-factor",
            HttpMethod.GET to "/api/v1/users/me/profile",
            HttpMethod.GET to "/api/v1/users/me/image-settings",
        ).forEach { (method, path) ->
            call(method, path, token, json = "{}").run {
                status shouldBe 403
                json("$.code") shouldBe "auth.scope-missing"
            }
        }
        call(HttpMethod.GET, "/api/v1/library/items", token).status shouldBe 200
    }

    @Test
    @Tag("CORE-AUTH-7")
    fun `the browser extension keeps its two permissions and cannot get the Android app's`() {
        // The extension asking for library permissions is refused before anything is stored.
        val asking =
            EXTENSION_REQUEST
                .replace("collections:read images:write", "collections:read library:read")
                .replace("CHALLENGE", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM")
        robin.post("/api/v1/auth/connect/check", asking).run {
            status shouldBe 400
            json("$.code") shouldBe "auth.scope-invalid"
        }
        robin.post("/api/v1/auth/connect", asking).status shouldBe 400

        // Its normal token still saves, and the library stays closed to it.
        val token = connect(robin, EXTENSION_REQUEST).json("$.accessToken") as String
        save(token, "mode=original", Color.PINK)
        call(HttpMethod.GET, "/api/v1/collection-names", token).status shouldBe 200
        listOf("/api/v1/library/items", "/api/v1/collections", "/api/v1/trash").forEach {
            call(HttpMethod.GET, it, token).run {
                status shouldBe 403
                json("$.code") shouldBe "auth.scope-missing"
            }
        }
        (robin.get("/api/v1/auth/devices").json("$[*].appName") as List<*>) shouldContain "Magnest for Chrome"
    }

    @Test
    fun `the published API names exactly the permissions the server checks for each endpoint`() {
        // given: every "Apps: token permission `x`" line of the description, as method, path and permission
        val spec = OpenAPIV3Parser().read(Path.of(System.getProperty("magnest.openapi.spec")).toUri().toString())
        val described =
            spec.paths.flatMap { (path, item) ->
                item.readOperationsMap().flatMap { (method, operation) ->
                    val line = operation.description.orEmpty().substringAfter("Apps: token permission", "")
                    SCOPE.findAll(line.substringBefore("\n")).map { Triple(method.name, path, it.groupValues[1]) }
                }
            }

        // then: the same as the declared endpoints, apart from the token's own endpoints open to any token
        val declared =
            (singleEndpoints + endpointGroups.flatMap { it.endpoints }).mapNotNull { endpoint ->
                endpoint.scope?.let { Triple(endpoint.method, endpoint.pathPattern, it.value) }
            }
        described.toSet() shouldBe declared.toSet()
        declared.size shouldBe declared.toSet().size
    }

    /** The connect page's check and confirmation by the signed-in [browser], then the app's code exchange. */
    private fun connect(
        browser: ApiClient,
        template: String,
    ): Reply {
        val verifier = base64Url.encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
        val challenge = base64Url.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val request = template.replace("CHALLENGE", challenge)
        val clientId = JsonPath.read<String>(request, "$.clientId")
        val redirectUri = JsonPath.read<String>(request, "$.redirectUri")
        browser.post("/api/v1/auth/connect/check", request).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/auth/connect/check", Request.Method.POST)
        }
        val approval = browser.post("/api/v1/auth/connect", request)
        approval.status shouldBe 200
        val redirect = approval.json("$.redirectUrl") as String
        redirect shouldStartWith "$redirectUri?code="
        val code =
            URI(redirect)
                .rawQuery
                .split('&')
                .first { it.startsWith("code=") }
                .removePrefix("code=")
        val grant =
            call(
                HttpMethod.POST,
                "/api/v1/auth/token",
                json =
                    """{"grantType":"authorization_code","code":"$code","redirectUri":"$redirectUri",
                    "clientId":"$clientId","codeVerifier":"$verifier"}""",
            )
        grant.status shouldBe 201
        grant.shouldMatchContract("/api/v1/auth/token", Request.Method.POST)
        return grant
    }

    /** A member invited by Robin, signed in in their own browser. */
    private fun member(username: String): ApiClient {
        val link = JsonPath.read<String>(robin.post("/api/v1/admin/invitations", "").body, "$.path")
        val browser = ApiClient(port)
        browser
            .post(
                "/api/v1/auth/join",
                """{"token":"${link.removePrefix("/join/")}","username":"$username","displayName":"$username",
                "password":"pw","email":"$username@example.com"}""",
            ).status shouldBe 201
        return browser
    }

    private fun save(
        token: String,
        query: String,
        color: Color,
    ): String {
        val saved =
            call(
                HttpMethod.POST,
                "/api/v1/images?$query",
                token,
                file = png(color),
                idempotencyKey = UUID.randomUUID().toString(),
            )
        saved.status shouldBe 201
        saved.shouldMatchContract("/api/v1/images", Request.Method.POST)
        return saved.json("$.item.id") as String
    }

    /** A request as the app sends it: no cookies, no CSRF token, the token in the header. */
    private fun call(
        method: HttpMethod,
        path: String,
        token: String? = null,
        json: String? = null,
        file: ByteArray? = null,
        idempotencyKey: String? = null,
    ): Reply {
        val reply =
            phone
                .method(method)
                .uri(path)
                .headers { headers ->
                    token?.let { headers.setBearerAuth(it) }
                    idempotencyKey?.let { headers.set("Idempotency-Key", it) }
                }.apply {
                    if (json != null) contentType(MediaType.APPLICATION_JSON).body(json)
                    if (file != null) contentType(MediaType.APPLICATION_OCTET_STREAM).body(file)
                }.exchange { _, response ->
                    Reply(response.statusCode.value(), response.headers, response.body.readAllBytes())
                }
        if (token != null) reply.headers[HttpHeaders.SET_COOKIE].orEmpty().shouldBeEmpty()
        return reply
    }

    private fun Reply.json(path: String): Any? = JsonPath.read(body, path)

    private fun ids(vararg ids: Any?) = """{"itemIds":[${ids.joinToString(",") { "\"$it\"" }}]}"""

    /** A plain image; [Color.BLUE] gives a noisy photo instead, which compressing makes smaller. */
    private fun png(color: Color): ByteArray {
        val photo = color == Color.BLUE
        val (width, height) = if (photo) 600 to 400 else 120 to 80
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        if (photo) {
            val random = Random(7)
            for (x in 0 until width) for (y in 0 until height) image.setRGB(x, y, random.nextInt(0xFFFFFF))
        } else {
            image.createGraphics().apply {
                this.color = color
                fillRect(0, 0, width, height)
                dispose()
            }
        }
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private companion object {
        val SCOPE = Regex("`([a-z]+:[a-z]+)`")
        const val ANDROID_REQUEST =
            """{"clientId":"magnest-android","redirectUri":"io.projectmagnest.android:/connected",
            "codeChallenge":"CHALLENGE","codeChallengeMethod":"S256","scope":"images:write library:read library:write",
            "state":"st","platform":"android"}"""
        const val EXTENSION_REQUEST =
            """{"clientId":"magnest-browser-extension",
            "redirectUri":"https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected",
            "codeChallenge":"CHALLENGE","codeChallengeMethod":"S256","scope":"collections:read images:write",
            "state":"st","platform":"chrome"}"""
    }
}
