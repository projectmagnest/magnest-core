package io.projectmagnest.core.updates

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.mockk.every
import io.mockk.mockk
import io.projectmagnest.core.backup.api.UpdateCopies
import io.projectmagnest.core.backup.api.UpdateCopy
import io.projectmagnest.core.backup.api.UpdateCopyFailedException
import io.projectmagnest.core.users.api.AccountPrincipal
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.boot.info.BuildProperties
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication
import org.springframework.test.web.servlet.request.RequestPostProcessor
import java.net.InetSocketAddress
import java.time.Instant
import java.util.Properties
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

data class TestAccount(
    override val userId: UserId,
    override val isAdmin: Boolean = false,
) : AccountPrincipal

fun signedInAs(
    user: UUID,
    admin: Boolean = false,
): RequestPostProcessor =
    authentication(
        UsernamePasswordAuthenticationToken.authenticated(
            TestAccount(UserId(user), isAdmin = admin),
            null,
            listOfNotNull(SimpleGrantedAuthority("ROLE_MEMBER"), SimpleGrantedAuthority("ROLE_ADMIN").takeIf { admin }),
        ),
    )

/** A small HTTP server standing in for GitHub or the updater; it records what it was asked. */
class FakeHttpServer {
    data class Call(
        val method: String,
        val path: String,
        val headers: Map<String, List<String>>,
        val body: String,
    )

    val calls = CopyOnWriteArrayList<Call>()
    val answers = ConcurrentHashMap<String, Pair<Int, String>>()
    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange -> answer(exchange) }
            start()
        }
    val url: String get() = "http://127.0.0.1:${server.address.port}"

    private fun answer(exchange: HttpExchange) {
        val body = exchange.requestBody.readAllBytes().decodeToString()
        calls += Call(exchange.requestMethod, exchange.requestURI.path, exchange.requestHeaders.toMap(), body)
        val (status, text) = answers["${exchange.requestMethod} ${exchange.requestURI.path}"] ?: (404 to "{}")
        val bytes = text.toByteArray()
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) exchange.responseBody.use { it.write(bytes) }
        exchange.close()
    }
}

/** Fakes of the contexts updates calls: users (who is an admin) and backup (the copy before an update). */
@TestConfiguration(proxyBeanMethods = false)
class UpdatesTestFakes {
    @Bean
    fun buildProperties() = BuildProperties(Properties().apply { setProperty("version", "0.1.0-alpha.2") })

    @Bean
    fun fakeUsers(): UsersFacade =
        mockk<UsersFacade> {
            every { findActiveUser(any()) } answers {
                val id = firstArg<UserId>()
                UserSummary(id, "user", "User", if (id.value in ADMINS) setOf(Role.ADMIN) else setOf(Role.MEMBER))
            }
        }

    @Bean
    fun fakeCopies() = FakeCopies()

    companion object {
        val ADMINS: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    }
}

class FakeCopies : UpdateCopies {
    var failWith: String? = null
    var made = 0

    override fun make(): UpdateCopy {
        failWith?.let { throw UpdateCopyFailedException(it, "no room") }
        made++
        return UpdateCopy(
            "20261225T120000Z_0.1.0-alpha.2",
            "0.1.0-alpha.2",
            Instant.parse("2026-12-25T12:00:00Z"),
            "202612251000",
            1000,
        )
    }

    override fun list(): List<UpdateCopy> = emptyList()
}
