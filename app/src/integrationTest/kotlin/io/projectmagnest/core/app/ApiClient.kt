package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import com.atlassian.oai.validator.model.SimpleResponse
import io.kotest.matchers.shouldBe
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.web.client.RestClient
import javax.sql.DataSource

/** One HTTP answer, read completely. */
class Reply(
    val status: Int,
    val headers: HttpHeaders,
    /** The body as it came, for files. */
    val bytes: ByteArray,
) {
    val body: String get() = bytes.toString(Charsets.UTF_8)

    fun cookie(name: String): String? =
        headers[HttpHeaders.SET_COOKIE]
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("$name=")
            ?.substringBefore(';')

    /** Checks the answer against the published OpenAPI description (contract test). */
    fun shouldMatchContract(
        path: String,
        method: Request.Method,
    ) {
        val response =
            SimpleResponse.Builder
                .status(status)
                .withContentType(headers.contentType?.toString() ?: MediaType.APPLICATION_JSON_VALUE)
                .withBody(body.ifEmpty { null })
                .build()
        ServerInfoIntegrationTest.contractValidator.validateResponse(path, method, response).messages shouldBe
            emptyList()
    }
}

/**
 * A browser-like client for integration tests: keeps cookies and sends the CSRF token the way the web app does
 * (cookie `XSRF-TOKEN` → header `X-XSRF-TOKEN`).
 */
class ApiClient(
    port: Int,
    private val defaultHeaders: Map<String, String> = emptyMap(),
) {
    private val client = RestClient.create("http://localhost:$port")
    val cookies = mutableMapOf<String, String>()

    fun get(path: String): Reply = send(HttpMethod.GET, path, null)

    fun post(
        path: String,
        json: String,
    ): Reply = send(HttpMethod.POST, path, json)

    fun delete(path: String): Reply = send(HttpMethod.DELETE, path, null)

    fun put(
        path: String,
        json: String? = null,
    ): Reply = send(HttpMethod.PUT, path, json)

    fun patch(
        path: String,
        json: String,
    ): Reply = send(HttpMethod.PATCH, path, json)

    /** Sends a file as the raw request body, like the web app's uploads. */
    fun upload(
        path: String,
        file: ByteArray,
    ): Reply = send(HttpMethod.POST, path, null, file)

    private fun send(
        method: HttpMethod,
        path: String,
        json: String?,
        file: ByteArray? = null,
    ): Reply {
        if (method != HttpMethod.GET && "XSRF-TOKEN" !in cookies) get("/api/v1/setup")
        val reply =
            client
                .method(method)
                .uri(path)
                .headers { headers ->
                    defaultHeaders.forEach { (name, value) -> headers.set(name, value) }
                    if (cookies.isNotEmpty()) {
                        headers.set(HttpHeaders.COOKIE, cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
                    }
                    cookies["XSRF-TOKEN"]?.let { headers.set("X-XSRF-TOKEN", it) }
                }.apply {
                    if (json != null) contentType(MediaType.APPLICATION_JSON).body(json)
                    if (file != null) contentType(MediaType.APPLICATION_OCTET_STREAM).body(file)
                }.exchange { _, response ->
                    Reply(
                        response.statusCode.value(),
                        response.headers,
                        response.body.readAllBytes(),
                    )
                }
        reply.headers[HttpHeaders.SET_COOKIE].orEmpty().forEach { header ->
            val (name, value) = header.substringBefore(';').split('=', limit = 2)
            if ("Max-Age=0" in header) cookies.remove(name) else cookies[name] = value
        }
        return reply
    }
}

/**
 * Puts the database back to a server that was just installed: no users, no sessions, no counts of wrong attempts, no
 * second factors, no connected apps, no saved images, no compression runs, default image settings, setup open.
 */
fun DataSource.resetToFreshInstallation() {
    connection.use { connection ->
        connection.createStatement().use {
            it.execute("TRUNCATE users.app_user CASCADE")
            it.execute("TRUNCATE auth.web_session")
            it.execute("TRUNCATE auth.failed_sign_in")
            it.execute("TRUNCATE auth.second_factor")
            it.execute("TRUNCATE auth.recovery_code")
            it.execute("TRUNCATE auth.pending_sign_in")
            it.execute("TRUNCATE auth.access_token, auth.authorization_code")
            it.execute("TRUNCATE users.one_time_link, users.account_notice")
            it.execute("UPDATE setup.installation SET setup_completed_at = NULL")
            it.execute(
                "UPDATE users.server_setting SET default_image_max_side = 1024, default_image_quality = 95, " +
                    "always_compress = false",
            )
            it.execute("TRUNCATE content.compression_run CASCADE")
            it.execute("TRUNCATE content.item, content.collection CASCADE")
            it.execute("TRUNCATE content.upload_request")
            it.execute("TRUNCATE storage.stored_file")
        }
    }
}

fun DataSource.countUsers(): Int =
    connection.use { connection ->
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT count(*) FROM users.app_user").use { result ->
                result.next()
                result.getInt(1)
            }
        }
    }

const val ADMIN_FORM = """{"username":"robin","displayName":"Robin","password":"secret","email":"robin@example.com"}"""

/** Signs in the admin of [ADMIN_FORM]. */
const val SIGN_IN_ROBIN = """{"login":"robin","password":"secret"}"""
