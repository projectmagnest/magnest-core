package io.projectmagnest.core.web

import io.projectmagnest.core.common.net.AddressRange
import io.projectmagnest.core.common.net.NetworkAddress
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Believes what a reverse proxy says about HTTPS and the visitor's address, but only if the request comes
 * directly from one of the [trustedProxies] (CORE-START-6). Otherwise anyone could fake it.
 *
 * - `X-Forwarded-Proto: https` makes [HttpServletRequest.isSecure] true and the scheme `https`.
 * - `X-Forwarded-For`: the right-most address that is not itself a trusted proxy becomes the remote address.
 *
 * Requests from other peers keep their real values; their forwarded headers have no effect.
 */
class TrustedProxyFilter(
    private val trustedProxies: List<AddressRange>,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        filterChain.doFilter(if (isFromTrustedProxy(request)) ForwardedRequest(request) else request, response)
    }

    override fun shouldNotFilterAsyncDispatch(): Boolean = false

    override fun shouldNotFilterErrorDispatch(): Boolean = false

    private fun isFromTrustedProxy(request: HttpServletRequest): Boolean =
        trustedProxies.isNotEmpty() && isTrusted(request.remoteAddr)

    private fun isTrusted(address: String): Boolean {
        val parsed = NetworkAddress.parse(address) ?: return false
        return trustedProxies.any { it.contains(parsed) }
    }

    private inner class ForwardedRequest(
        request: HttpServletRequest,
    ) : HttpServletRequestWrapper(request) {
        private val secure: Boolean =
            request
                .getHeader(FORWARDED_PROTO)
                ?.substringBefore(',')
                ?.trim()
                .equals("https", ignoreCase = true) || request.isSecure

        private val clientAddress: String =
            request
                .getHeader(FORWARDED_FOR)
                ?.split(',')
                ?.map { it.trim() }
                ?.lastOrNull { it.isNotEmpty() && !isTrusted(it) }
                ?.let(NetworkAddress::parse)
                ?.toString()
                ?: request.remoteAddr

        override fun isSecure(): Boolean = secure

        override fun getScheme(): String = if (secure) "https" else super.getScheme()

        override fun getRemoteAddr(): String = clientAddress

        override fun getRemoteHost(): String = clientAddress
    }

    companion object {
        const val FORWARDED_PROTO = "X-Forwarded-Proto"
        const val FORWARDED_FOR = "X-Forwarded-For"

        fun of(settings: List<String>): TrustedProxyFilter =
            TrustedProxyFilter(settings.filter { it.isNotBlank() }.map(AddressRange::parse))
    }
}
