package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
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
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import javax.imageio.ImageIO
import javax.sql.DataSource

/**
 * The browser extension's journey over real HTTP, every JSON answer checked against the contract: check the server's
 * identity, connect on the connect page, exchange the code, list collections, create one, save images with the page
 * address and a key, repeat a request, and be signed out from Devices (CORE-AUTH-7, 8, EXT-CONN, EXT-IMG, EXT-QUEUE).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
class BrowserExtensionIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
) {
    private lateinit var robin: ApiClient
    private val extension = RestClient.create("http://localhost:$port")
    private val redirectUri = "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected"
    private val base64Url = Base64.getUrlEncoder().withoutPadding()

    @BeforeEach
    fun signedInUser() {
        dataSource.resetToFreshInstallation()
        robin = ApiClient(port)
        robin.post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
    }

    @Test
    @Tag("CORE-AUTH-7")
    @Tag("CORE-AUTH-8")
    @Tag("EXT-CONN-1")
    @Tag("EXT-CONN-4")
    @Tag("EXT-IMG-1")
    @Tag("CORE-IMG-14")
    @Tag("EXT-IMG-2")
    @Tag("EXT-QUEUE-3")
    fun `an extension connects, saves images once each, and stops working when signed out from Devices`() {
        // The extension checks the server first and pins its identity.
        val info = call(HttpMethod.GET, "/api/v1/server/info")
        info.shouldMatchContract("/api/v1/server/info", Request.Method.GET)
        val publicKey = info.json("$.identity.publicKey") as String
        proveIdentity(publicKey)

        // The connect page asks the signed-in user, who confirms.
        val verifier = base64Url.encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
        val challenge = base64Url.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val request =
            """{"clientId":"magnest-browser-extension","redirectUri":"$redirectUri","codeChallenge":"$challenge",
            "codeChallengeMethod":"S256","scope":"collections:read images:write","state":"st","platform":"chrome"}"""
        robin.post("/api/v1/auth/connect/check", request).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/auth/connect/check", Request.Method.POST)
            json("$.appName") shouldBe "Magnest for Chrome"
        }
        val approval = robin.post("/api/v1/auth/connect", request)
        approval.status shouldBe 200
        approval.shouldMatchContract("/api/v1/auth/connect", Request.Method.POST)
        val redirect = URI(approval.json("$.redirectUrl") as String)
        redirect.toString() shouldStartWith redirectUri
        val code =
            redirect.query
                .split('&')
                .first { it.startsWith("code=") }
                .removePrefix("code=")

        // The extension exchanges the code, without cookies.
        val grant =
            call(
                HttpMethod.POST,
                "/api/v1/auth/token",
                json =
                    """{"grantType":"authorization_code","code":"$code","redirectUri":"$redirectUri",
                    "clientId":"magnest-browser-extension","codeVerifier":"$verifier"}""",
            )
        grant.status shouldBe 201
        grant.shouldMatchContract("/api/v1/auth/token", Request.Method.POST)
        grant.json("$.serverIdentity.publicKey") shouldBe publicKey
        val token = grant.json("$.accessToken") as String

        // It reads what its save popup needs: the user's size, quality and last choice (CORE-IMG-14, 16).
        call(HttpMethod.GET, "/api/v1/images/save-options", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/images/save-options", Request.Method.GET)
            json("$.compression.maxSide") shouldBe 1024
            json("$.compression.quality") shouldBe 95
            json("$.originalsAllowed") shouldBe true
        }

        // It lists collections, creates one and saves into it.
        call(HttpMethod.GET, "/api/v1/collection-names", token).run {
            status shouldBe 200
            shouldMatchContract("/api/v1/collection-names", Request.Method.GET)
        }
        val collection = call(HttpMethod.POST, "/api/v1/collections", token, json = """{"name":"From the web"}""")
        collection.status shouldBe 201
        val collectionId = collection.json("$.id") as String
        val key = UUID.randomUUID().toString()
        val path =
            "/api/v1/images?mode=original&collectionId=$collectionId&screenshot=true" +
                "&sourceUrl=https://example.org/page"
        val saved = call(HttpMethod.POST, path, token, file = png(), idempotencyKey = key)
        saved.status shouldBe 201
        saved.shouldMatchContract("/api/v1/images", Request.Method.POST)
        val itemId = saved.json("$.item.id") as String

        // The connection broke before the answer arrived: the repeat saves nothing.
        call(HttpMethod.POST, path, token, file = png(), idempotencyKey = key).run {
            status shouldBe 201
            headers.getFirst("Idempotent-Replayed") shouldBe "true"
            json("$.item.id") shouldBe itemId
        }
        call(HttpMethod.GET, "/api/v1/collection-names", token).json("$[*].name") shouldBe listOf("From the web")

        // The token opens nothing else; the user sees the details in the web app.
        call(HttpMethod.GET, "/api/v1/items/$itemId", token).run {
            status shouldBe 403
            json("$.code") shouldBe "auth.scope-missing"
        }
        call(HttpMethod.GET, "/api/v1/admin/users", token).status shouldBe 403
        robin.get("/api/v1/items/$itemId").run {
            json("$.sourceUrl") shouldBe "https://example.org/page"
            json("$.screenshot") shouldBe true
        }
        robin.get("/api/v1/library/items").json("$.items.length()") shouldBe 1

        // Devices lists the extension; signing it out ends its access at once.
        val devices = robin.get("/api/v1/auth/devices")
        devices.shouldMatchContract("/api/v1/auth/devices", Request.Method.GET)
        (devices.json("$[*].kind") as List<*>) shouldContain "extension"
        val deviceId = devices.json("$[?(@.kind == 'extension')].id").let { (it as List<*>).single() }
        robin.delete("/api/v1/auth/devices/$deviceId").status shouldBe 204
        call(HttpMethod.GET, "/api/v1/collection-names", token).run {
            status shouldBe 401
            json("$.code") shouldBe "auth.token-invalid"
        }
    }

    private fun proveIdentity(publicKey: String) {
        val nonce = base64Url.encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
        val proof = call(HttpMethod.POST, "/api/v1/server/identity-proof", json = """{"nonce":"$nonce"}""")
        proof.status shouldBe 200
        proof.shouldMatchContract("/api/v1/server/identity-proof", Request.Method.POST)
        val x509 = Base64.getDecoder().decode("MCowBQYDK2VwAyEA") + Base64.getUrlDecoder().decode(publicKey)
        Signature.getInstance("Ed25519").run {
            initVerify(KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(x509)))
            update("magnest-identity-v1\n$nonce".toByteArray())
            verify(Base64.getUrlDecoder().decode(proof.json("$.signature") as String))
        } shouldBe true
    }

    /** A request as the extension sends it: no cookies, its own origin, a token if it has one. */
    private fun call(
        method: HttpMethod,
        path: String,
        token: String? = null,
        json: String? = null,
        file: ByteArray? = null,
        idempotencyKey: String? = null,
    ): Reply {
        val reply =
            extension
                .method(method)
                .uri(path)
                .headers { headers ->
                    headers.set(HttpHeaders.ORIGIN, "chrome-extension://abcdefghijklmnopabcdefghijklmnop")
                    token?.let { headers.setBearerAuth(it) }
                    idempotencyKey?.let { headers.set("Idempotency-Key", it) }
                }.apply {
                    if (json != null) contentType(MediaType.APPLICATION_JSON).body(json)
                    if (file != null) contentType(MediaType.APPLICATION_OCTET_STREAM).body(file)
                }.exchange { _, response ->
                    Reply(response.statusCode.value(), response.headers, response.body.readAllBytes())
                }
        // Apps get no cookies: with a token, the code exchange and the identity proof.
        if (token != null || method == HttpMethod.POST) reply.headers[HttpHeaders.SET_COOKIE].orEmpty().shouldBeEmpty()
        return reply
    }

    private fun Reply.json(path: String): Any? = JsonPath.read(body, path)

    private fun png(): ByteArray {
        val image = BufferedImage(120, 80, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            color = Color.MAGENTA
            fillRect(0, 0, 120, 80)
            dispose()
        }
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }
}
