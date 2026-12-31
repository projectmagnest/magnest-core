package io.projectmagnest.core.app

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.core.io.ClassPathResource
import org.springframework.http.MediaType
import javax.sql.DataSource

/**
 * The web app's files over real HTTP: the browser icons with their own content type, signed out and signed in,
 * never index.html in their place; client routes get index.html; both are checked again on every load (no-cache).
 * The files are the real bundle that :web built into classpath:/static.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
class WebAppIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
) {
    private lateinit var browser: ApiClient

    @BeforeEach
    fun freshServer() {
        dataSource.resetToFreshInstallation()
        browser = ApiClient(port)
    }

    private fun signIn() {
        browser.post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
    }

    private fun checkIcons() {
        ICONS.forEach { (path, type) ->
            val reply = browser.get(path)
            reply.status shouldBe 200
            reply.headers.contentType?.toString() shouldBe type
            reply.bytes.contentEquals(ClassPathResource("static$path").contentAsByteArray) shouldBe true
            reply.headers.cacheControl shouldBe "no-cache"
        }
    }

    @Test
    fun `the browser icons are served with their own content type before signing in`() {
        checkIcons()
        browser.get("/favicon.svg").body shouldContain "@media (prefers-color-scheme:dark)"
    }

    @Test
    fun `the browser icons are served with their own content type when signed in`() {
        signIn()

        checkIcons()
    }

    @Test
    fun `favicon ico is the icon, not the web app page`() {
        val reply = browser.get("/favicon.ico")

        reply.headers.contentType?.isCompatibleWith(MediaType.TEXT_HTML) shouldBe false
        reply.body shouldNotContain "<html"
    }

    @Test
    fun `a missing file answers 404, never index html`() {
        listOf("/apple-touch-icon-precomposed.png", "/favicon-32x32.png", "/assets/index-old.js", "/assets/x").forEach {
            browser.get(it).status shouldBe 404
        }
    }

    @Test
    fun `a page opened by its address gets index html with the icon links, checked again on every load`() {
        signIn()

        listOf("/", "/collections/0b6f3c4e-2f1a-4f55-9d41-6a2b8f0c1d2e", "/settings/devices").forEach {
            val reply = browser.get(it)
            reply.status shouldBe 200
            reply.headers.contentType?.isCompatibleWith(MediaType.TEXT_HTML) shouldBe true
            reply.headers.cacheControl shouldBe "no-cache"
            listOf("favicon\\.ico", "favicon\\.svg", "apple-touch-icon\\.png").forEach { file ->
                reply.body shouldContain Regex("""href="/$file\?v=[0-9a-f]{8}"""")
            }
        }
    }

    private companion object {
        val ICONS =
            listOf(
                "/favicon.ico" to "image/x-icon",
                "/favicon.svg" to "image/svg+xml",
                "/apple-touch-icon.png" to "image/png",
            )
    }
}
