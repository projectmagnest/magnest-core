package io.projectmagnest.core.updates.adapter.outbound.updater

import com.fasterxml.jackson.annotation.JsonProperty
import io.projectmagnest.core.updates.application.port.Updater
import io.projectmagnest.core.updates.domain.UpdaterRefusedException
import io.projectmagnest.core.updates.domain.UpdaterStatus
import io.projectmagnest.core.updates.domain.UpdaterUnreachableException
import org.springframework.http.HttpStatusCode
import org.springframework.http.client.ClientHttpResponse
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import java.io.IOException
import java.net.http.HttpClient
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.UUID

/**
 * The updater's HTTP API (updater/docs/api.md) on the internal network `updater`, with the key the updater created
 * in the volume both of them mount ([keyFile], read-only for Magnest). Without a URL or a key, there is no updater
 * (CORE-UPD-7). The key is read again for every request, so an updater that starts later is found.
 */
class HttpUpdater(
    builder: RestClient.Builder,
    private val url: String?,
    private val keyFile: Path,
) : Updater {
    private val client =
        builder
            .requestFactory(
                JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build()).apply {
                    setReadTimeout(TIMEOUT)
                },
            ).build()

    override fun status(): UpdaterStatus? {
        val key = key() ?: return null
        return try {
            client
                .get()
                .uri("$url/v1/status")
                .header("Authorization", "Bearer $key")
                .retrieve()
                .body(StatusJson::class.java)
                ?.toStatus()
        } catch (_: RestClientException) {
            null
        }
    }

    override fun download(
        runId: UUID,
        version: String,
    ) = post("/v1/downloads", mapOf("runId" to runId.toString(), "version" to version))

    override fun switchTo(
        runId: UUID,
        version: String,
        copyId: String,
    ) = post("/v1/switches", mapOf("runId" to runId.toString(), "version" to version, "copyId" to copyId))

    private fun refusal(response: ClientHttpResponse): UpdaterRefusedException {
        val error = runCatching { response.body.readAllBytes().decodeToString() }.getOrDefault("")
        return UpdaterRefusedException(codeIn(error), "The updater refused: ${response.statusCode} $error")
    }

    private fun send(
        path: String,
        body: Map<String, String>,
        key: String,
    ) {
        client
            .post()
            .uri("$url$path")
            .header("Authorization", "Bearer $key")
            .body(body)
            .retrieve()
            .onStatus(HttpStatusCode::isError) { _, response -> throw refusal(response) }
            .toBodilessEntity()
    }

    private fun post(
        path: String,
        body: Map<String, String>,
    ) {
        val key = key() ?: throw UpdaterUnreachableException("The updater is not installed")
        val failure = runCatching { send(path, body, key) }.exceptionOrNull() ?: return
        throw when (failure) {
            is UpdaterRefusedException -> {
                failure
            }

            is RestClientResponseException -> {
                UpdaterRefusedException(
                    "updater.refused",
                    failure.message ?: "refused",
                    failure,
                )
            }

            else -> {
                UpdaterUnreachableException("The updater cannot be reached: ${failure.message}", failure)
            }
        }
    }

    private fun codeIn(error: String) = CODE.find(error)?.groupValues?.get(1) ?: "updater.refused"

    private fun key(): String? {
        if (url.isNullOrBlank()) return null
        return try {
            Files.readString(keyFile).trim().takeIf { it.isNotEmpty() }
        } catch (_: IOException) {
            null
        }
    }

    private data class StatusJson(
        @param:JsonProperty("phase") val phase: String?,
        @param:JsonProperty("runId") val runId: String?,
        @param:JsonProperty("errorCode") val errorCode: String?,
        @param:JsonProperty("details") val details: List<String>?,
    ) {
        fun toStatus() =
            UpdaterStatus(
                phase =
                    UpdaterStatus.Phase.entries.firstOrNull { it.name == phase?.uppercase()?.replace('-', '_') }
                        ?: UpdaterStatus.Phase.IDLE,
                runId = runId?.let { runCatching { UUID.fromString(it) }.getOrNull() },
                errorCode = errorCode,
                details = details.orEmpty(),
            )
    }

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(10)
        val CODE = Regex(""""code"\s*:\s*"([a-z0-9.-]+)"""")
    }
}
