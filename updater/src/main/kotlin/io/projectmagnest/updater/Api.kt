package io.projectmagnest.updater

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.HexFormat
import java.util.concurrent.Executors

/**
 * The updater's API (updater/docs/api.md): three fixed requests, each with the key; everything else is refused.
 * No request carries an image name, a command, a path or an environment variable.
 */
class Api(
    private val engine: Engine,
    private val key: String,
) {
    fun start(port: Int): HttpServer =
        HttpServer.create(InetSocketAddress(port), 0).apply {
            executor = Executors.newVirtualThreadPerTaskExecutor()
            createContext("/") { exchange -> exchange.use { handle(it) } }
            start()
        }

    private fun handle(exchange: HttpExchange) {
        val request = "${exchange.requestMethod} ${exchange.requestURI.rawPath}"
        when {
            exchange.requestURI.rawQuery != null || request !in ROUTES -> {
                answer(
                    exchange,
                    NOT_FOUND,
                    error("updater.not-found", "Not here"),
                )
            }

            !hasKey(
                exchange,
            ) -> {
                answer(exchange, UNAUTHORIZED, error("updater.key-required", "The key is missing or wrong"))
            }

            request == STATUS -> {
                answer(exchange, OK, statusJson())
            }

            else -> {
                post(exchange, request)
            }
        }
    }

    private fun post(
        exchange: HttpExchange,
        request: String,
    ) {
        val type = exchange.requestHeaders.getFirst("Content-Type").orEmpty()
        val body = readBody(exchange)
        val json = body?.let { runCatching { Json.parse(it).asObject() }.getOrNull() }
        val fields = if (request == DOWNLOADS) DOWNLOAD_FIELDS else SWITCH_FIELDS
        if (!type.startsWith("application/json") || json == null || json.keys != fields) {
            return answer(
                exchange,
                BAD_REQUEST,
                error("updater.bad-request", "JSON with exactly ${fields.joinToString()}"),
            )
        }
        val answer =
            if (request == DOWNLOADS) {
                engine.download(json.string("runId"), json.string("version"))
            } else {
                engine.switchTo(json.string("runId"), json.string("version"), json.string("copyId"))
            }
        answer(
            exchange,
            answer.status,
            if (answer.code ==
                null
            ) {
                statusJson()
            } else {
                error(answer.code, answer.message.orEmpty())
            },
        )
    }

    private fun readBody(exchange: HttpExchange): String? {
        val bytes = exchange.requestBody.readNBytes(MAX_BODY + 1)
        return if (bytes.size > MAX_BODY) null else bytes.decodeToString()
    }

    /** Constant time, so that the key cannot be guessed one character at a time. */
    private fun hasKey(exchange: HttpExchange): Boolean {
        val header = exchange.requestHeaders.getFirst("Authorization").orEmpty()
        return header.startsWith(BEARER) &&
            MessageDigest.isEqual(header.removePrefix(BEARER).toByteArray(), key.toByteArray())
    }

    private fun statusJson(): String {
        val state = engine.status()
        return Json.write(
            mapOf(
                "phase" to state.phase.wire,
                "runId" to state.runId,
                "errorCode" to state.errorCode,
                "details" to state.details,
            ),
        )
    }

    private fun error(
        code: String,
        message: String,
    ) = Json.write(mapOf("code" to code, "message" to message))

    private fun answer(
        exchange: HttpExchange,
        status: Int,
        json: String,
    ) {
        val bytes = json.toByteArray()
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.responseHeaders.add("Cache-Control", "no-store")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    companion object {
        private const val STATUS = "GET /v1/status"
        private const val DOWNLOADS = "POST /v1/downloads"
        private const val SWITCHES = "POST /v1/switches"
        private val ROUTES = setOf(STATUS, DOWNLOADS, SWITCHES)
        private val DOWNLOAD_FIELDS = setOf("runId", "version")
        private val SWITCH_FIELDS = setOf("runId", "version", "copyId")
        private const val BEARER = "Bearer "
        private const val MAX_BODY = 1024
        private const val OK = 200
        private const val BAD_REQUEST = 400
        private const val UNAUTHORIZED = 401
        private const val NOT_FOUND = 404
    }
}

/** The key Magnest sends: made once, 256 bits, in the volume `magnest-updater-key` (read-only for Magnest). */
object KeyFile {
    private const val BYTES = 32

    fun readOrCreate(dir: Path): String {
        val file = dir.resolve("key")
        if (Files.isRegularFile(
                file,
            )
        ) {
            Files
                .readString(file)
                .trim()
                .takeIf { it.length == BYTES * 2 }
                ?.let { return it }
        }
        val bytes = ByteArray(BYTES).also { SecureRandom().nextBytes(it) }
        val key = HexFormat.of().formatHex(bytes)
        DurableFile.replace(file, key)
        // Magnest runs as another user and reads the key through its read-only mount of this volume.
        runCatching { Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--")) }
        return key
    }
}
