package io.projectmagnest.core.web

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import jakarta.servlet.http.HttpServletRequest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse

@Tag("CORE-START-6")
class TrustedProxyFilterTest {
    private val filter = TrustedProxyFilter.of(listOf("172.18.0.0/16", "10.0.0.5"))

    @Test
    fun `believes https and the visitor address from a trusted proxy`() {
        val seen = filtered(from = "172.18.0.3", proto = "https", forwardedFor = "203.0.113.7, 10.0.0.5")

        seen.isSecure shouldBe true
        seen.scheme shouldBe "https"
        seen.remoteAddr shouldBe "203.0.113.7"
    }

    @Test
    fun `ignores forwarded headers from anyone else`() {
        val seen = filtered(from = "198.51.100.1", proto = "https", forwardedFor = "203.0.113.7")

        seen.isSecure shouldBe false
        seen.scheme shouldBe "http"
        seen.remoteAddr shouldBe "198.51.100.1"
    }

    @Test
    fun `ignores forwarded headers when no proxy is configured`() {
        val seen =
            filtered(
                from = "172.18.0.3",
                proto = "https",
                forwardedFor = "203.0.113.7",
                TrustedProxyFilter.of(emptyList()),
            )

        seen.isSecure shouldBe false
        seen.remoteAddr shouldBe "172.18.0.3"
    }

    @Test
    fun `plain http through a trusted proxy stays plain`() {
        val seen = filtered(from = "10.0.0.5", proto = "http", forwardedFor = null)

        seen.isSecure shouldBe false
        seen.remoteAddr shouldBe "10.0.0.5"
    }

    @Test
    fun `keeps the proxy address when the forwarded address is garbage`() {
        filtered(from = "10.0.0.5", proto = null, forwardedFor = "unknown").remoteAddr shouldBe "10.0.0.5"
    }

    @Test
    fun `refuses an invalid setting`() {
        shouldThrow<IllegalArgumentException> { TrustedProxyFilter.of(listOf("my-proxy")) }
    }

    private fun filtered(
        from: String,
        proto: String?,
        forwardedFor: String?,
        filter: TrustedProxyFilter = this.filter,
    ): HttpServletRequest {
        val request =
            MockHttpServletRequest("GET", "/api/v1/setup").apply {
                remoteAddr = from
                proto?.let { addHeader(TrustedProxyFilter.FORWARDED_PROTO, it) }
                forwardedFor?.let { addHeader(TrustedProxyFilter.FORWARDED_FOR, it) }
            }
        val chain = MockFilterChain()
        filter.doFilter(request, MockHttpServletResponse(), chain)
        return chain.request as HttpServletRequest
    }
}
