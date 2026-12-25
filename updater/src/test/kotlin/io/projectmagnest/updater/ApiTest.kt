package io.projectmagnest.updater

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/** The HTTP API: the key, the three requests and nothing else (updater/docs/api.md). */
@Tag("CORE-UPD-4")
@Tag("security")
class ApiTest {
    private val installation = TestInstallation()
    private val docker =
        FakeDocker().also {
            it.envVersion = { installation.env.version() }
            it.official(NEW)
        }
    private val engine =
        Engine(
            installation.store,
            installation.env,
            docker,
            installation.copies,
            background = { it.run() },
            ownVersion = OLD,
        )
    private val key = KeyFile.readOrCreate(installation.stateDir.resolve("key-volume").also { it.toFile().mkdirs() })
    private val server = Api(engine, key).start(0)
    private val client = HttpClient.newHttpClient()

    @AfterEach
    fun stop() = server.stop(0)

    private fun call(
        method: String,
        path: String,
        body: String? = null,
        auth: String? = "Bearer $key",
        type: String = "application/json",
    ): HttpResponse<String> {
        val request =
            HttpRequest
                .newBuilder(URI.create("http://127.0.0.1:${server.address.port}$path"))
                .method(
                    method,
                    body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody(),
                ).header("Content-Type", type)
                .apply { auth?.let { header("Authorization", it) } }
                .build()
        return client.send(request, HttpResponse.BodyHandlers.ofString())
    }

    @Test
    fun `status with the key`() {
        call("GET", "/v1/status").let {
            it.statusCode() shouldBe 200
            it.body() shouldBe """{"phase":"idle","runId":null,"errorCode":null,"details":[]}"""
        }
    }

    @Test
    fun `nothing without the key or with another one`() {
        call("GET", "/v1/status", auth = null).statusCode() shouldBe 401
        call("GET", "/v1/status", auth = "Bearer ${key.reversed()}").statusCode() shouldBe 401
        call("GET", "/v1/status", auth = key).statusCode() shouldBe 401
        call("POST", "/v1/downloads", """{"runId":"$RUN","version":"$NEW"}""", auth = null).statusCode() shouldBe 401
        docker.calls shouldBe emptyList()
    }

    @Test
    fun `only the three requests`() {
        listOf(
            "GET /",
            "GET /v1/statuses",
            "DELETE /v1/status",
            "GET /v1/downloads",
            "POST /v1/status",
            "PUT /v1/switches",
            "POST /v1/containers",
        ).forEach { request ->
            val (method, path) = request.split(" ")
            call(method, path).statusCode() shouldBe 404
        }
        call("GET", "/v1/status?image=evil").statusCode() shouldBe 404
    }

    @Test
    fun `only the fields of a request, as JSON, small`() {
        call(
            "POST",
            "/v1/downloads",
            """{"runId":"$RUN","version":"$NEW","image":"evil/magnest"}""",
        ).statusCode() shouldBe
            400
        call("POST", "/v1/downloads", """{"runId":"$RUN"}""").statusCode() shouldBe 400
        call(
            "POST",
            "/v1/downloads",
            """{"runId":"$RUN","version":"$NEW"}""",
            type = "text/plain",
        ).statusCode() shouldBe
            400
        call("POST", "/v1/downloads", "not json").statusCode() shouldBe 400
        call("POST", "/v1/downloads", """{"runId":"$RUN","version":"${"9".repeat(2000)}"}""").statusCode() shouldBe 400
        call("POST", "/v1/downloads", """{"runId":"$RUN","version":7}""").statusCode() shouldBe 400
        docker.calls shouldBe emptyList()
    }

    @Test
    fun `download and switch`() {
        call("POST", "/v1/downloads", """{"runId":"$RUN","version":"$NEW"}""").let {
            it.statusCode() shouldBe 202
            it.body() shouldContain """"phase":"downloaded""""
        }
        call("POST", "/v1/switches", """{"runId":"$RUN","version":"$NEW","copyId":"../$COPY"}""").let {
            it.statusCode() shouldBe 400
            it.body() shouldContain "updater.bad-request"
        }
        call("POST", "/v1/switches", """{"runId":"$RUN","version":"$NEW","copyId":"$COPY"}""").statusCode() shouldBe 202

        call("GET", "/v1/status").body() shouldContain """"phase":"succeeded""""
    }

    @Test
    fun `the key is made once and kept`() {
        val dir = installation.stateDir.resolve("other-key").also { it.toFile().mkdirs() }
        val first = KeyFile.readOrCreate(dir)

        first.length shouldBe 64
        KeyFile.readOrCreate(dir) shouldBe first
    }
}
