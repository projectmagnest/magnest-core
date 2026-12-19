package io.projectmagnest.core.web

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * Reverse proxies whose `X-Forwarded-Proto` and `X-Forwarded-For` headers Magnest believes (CORE-START-6).
 *
 * @property trustedProxies IP addresses or CIDR ranges, e.g. `172.18.0.0/16` (MAGNEST_TRUSTED_PROXIES,
 *   comma-separated). Empty by default: forwarded headers are then ignored.
 */
@ConfigurationProperties(prefix = "magnest")
data class TrustedProxyProperties(
    val trustedProxies: List<String> = emptyList(),
)
