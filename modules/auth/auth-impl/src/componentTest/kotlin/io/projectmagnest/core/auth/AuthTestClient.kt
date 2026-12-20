package io.projectmagnest.core.auth

import io.kotest.matchers.nulls.shouldNotBeNull
import io.projectmagnest.core.auth.domain.Totp
import jakarta.servlet.http.Cookie
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.time.Instant

/**
 * A browser for auth's component tests: it goes through the real CSRF flow (a GET for the `XSRF-TOKEN` cookie, then
 * the header), and sends its cookies with every request.
 */
class AuthTestClient(
    private val mockMvc: MockMvc,
    var address: String = "127.0.0.1",
) {
    val cookies = mutableMapOf<String, Cookie>()

    fun get(path: String): ResultActionsDsl =
        send(
            mockMvc.get(path) {
                sendCookies()
                with { it.apply { remoteAddr = address } }
            },
        )

    fun post(
        path: String,
        json: String? = null,
    ): ResultActionsDsl = send(mockMvc.post(path) { prepare(json) })

    fun delete(path: String): ResultActionsDsl = send(mockMvc.delete(path) { prepare(null) })

    fun signIn(
        login: String,
        password: String,
    ): ResultActionsDsl = post("/api/v1/auth/sign-in", """{"login":"$login","password":"$password"}""")

    fun cookie(name: String): Cookie? = cookies[name]

    private fun MockHttpServletRequestDsl.prepare(json: String?) {
        val csrf = csrfToken()
        if (json != null) {
            contentType = MediaType.APPLICATION_JSON
            content = json
        }
        sendCookies()
        header("X-XSRF-TOKEN", csrf)
        with { it.apply { remoteAddr = address } }
    }

    /** Keeps what the server set, drops what it cleared, like a browser. */
    private fun send(result: ResultActionsDsl): ResultActionsDsl {
        result.andReturn().response.getHeaders("Set-Cookie").forEach { header ->
            val name = header.substringBefore('=')
            val value = header.substringAfter('=').substringBefore(';')
            if (value.isEmpty() ||
                header.contains("Max-Age=0")
            ) {
                cookies.remove(name)
            } else {
                cookies[name] = Cookie(name, value)
            }
        }
        return result
    }

    private fun csrfToken(): String {
        cookies["XSRF-TOKEN"]?.let { return it.value }
        val cookie =
            mockMvc
                .get("/api/v1/auth/session")
                .andReturn()
                .response
                .getCookie("XSRF-TOKEN")
                .shouldNotBeNull()
        cookies[cookie.name] = Cookie(cookie.name, cookie.value)
        return cookie.value
    }

    private fun MockHttpServletRequestDsl.sendCookies() {
        if (cookies.isNotEmpty()) cookie(*cookies.values.toTypedArray())
    }

    companion object {
        private const val BASE32_BITS = 5

        /** The authenticator app's code for [base32Secret] at [step] (default: now). */
        fun appCode(
            base32Secret: String,
            step: Long = Totp.stepAt(Instant.now()),
        ): String = Totp.code(decodeBase32(base32Secret), step)

        /** The secret's bytes, as the authenticator app reads them from the Base32 text. */
        fun decodeBase32(text: String): ByteArray {
            val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
            var buffer = 0
            var bits = 0
            val out = mutableListOf<Byte>()
            for (char in text) {
                buffer = (buffer shl BASE32_BITS) or alphabet.indexOf(char)
                bits += BASE32_BITS
                if (bits >= Byte.SIZE_BITS) {
                    out += (buffer shr (bits - Byte.SIZE_BITS)).toByte()
                    bits -= Byte.SIZE_BITS
                }
            }
            return out.toByteArray()
        }
    }
}
