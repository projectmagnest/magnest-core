package io.projectmagnest.core.updates.adapter.outbound.github

import com.fasterxml.jackson.annotation.JsonProperty
import io.projectmagnest.core.updates.application.port.ReleaseSource
import io.projectmagnest.core.updates.domain.Release
import io.projectmagnest.core.updates.domain.ReleaseSourceUnavailableException
import io.projectmagnest.core.updates.domain.Version
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.net.http.HttpClient
import java.time.Duration
import java.time.Instant

/**
 * The public list of Magnest releases from the GitHub API, without a token (60 requests per hour and address, far
 * more than one a day). It sends nothing about the server: no version, no id, only a plain `User-Agent: Magnest`,
 * which GitHub requires. Drafts and tags that are not release versions are left out.
 */
class GitHubReleaseSource(
    builder: RestClient.Builder,
    private val url: String,
) : ReleaseSource {
    private val client =
        builder
            .requestFactory(
                JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build()).apply {
                    setReadTimeout(TIMEOUT)
                },
            ).defaultHeader("Accept", "application/vnd.github+json")
            .defaultHeader("User-Agent", "Magnest")
            .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
            .build()

    override fun published(): List<Release> {
        val releases =
            try {
                client
                    .get()
                    .uri(url)
                    .retrieve()
                    .body(Array<GitHubRelease>::class.java)
            } catch (e: RestClientException) {
                throw ReleaseSourceUnavailableException("GitHub's list of releases could not be read: ${e.message}", e)
            } ?: throw ReleaseSourceUnavailableException("GitHub sent an empty answer")
        return releases
            .filter { it.draft != true }
            .mapNotNull { release ->
                Version.parseOrNull(release.tagName.orEmpty().removePrefix("v"))?.let {
                    Release(it, release.publishedAt, release.body.orEmpty())
                }
            }
    }

    /** The fields of GitHub's release object that are used. */
    private data class GitHubRelease(
        @param:JsonProperty("tag_name") val tagName: String?,
        @param:JsonProperty("draft") val draft: Boolean?,
        @param:JsonProperty("published_at") val publishedAt: Instant?,
        @param:JsonProperty("body") val body: String?,
    )

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(20)
    }
}
