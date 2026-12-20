package io.projectmagnest.core.auth.config

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.AuthTestClient
import io.projectmagnest.core.auth.FakeUsersFacade
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpHeaders
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.ProviderNotFoundException
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.util.Base64
import java.util.UUID

@AuthComponentTest
@Tag("CORE-AUTH-1")
class SecurityConfigurationComponentTest(
    @Autowired private val context: ApplicationContext,
    @Autowired private val authenticationManager: AuthenticationManager,
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val dsl: DSLContext,
) {
    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM auth.web_session")
    }

    @Test
    @Tag("CORE-USER-4")
    fun `user management is for admins only, whatever its controllers check`() {
        // given
        val member = UserSummary(UserId(UUID.randomUUID()), "mark", "Mark", setOf(Role.MEMBER))
        val admin = UserSummary(UserId(UUID.randomUUID()), "alex", "Alex", setOf(Role.ADMIN, Role.MEMBER))
        users.addUser(member, "pw", "mark")
        users.addUser(admin, "pw", "alex")
        val memberBrowser = AuthTestClient(mockMvc).also { it.signIn("mark", "pw") }
        val adminBrowser = AuthTestClient(mockMvc).also { it.signIn("alex", "pw") }

        // then: no controller here, so an admin gets past security to "not found"
        mockMvc.get("/api/v1/admin/users").andExpect { status { isUnauthorized() } }
        memberBrowser.get("/api/v1/admin/users").andExpect { status { isForbidden() } }
        adminBrowser.get("/api/v1/admin/users").andExpect { status { isNotFound() } }
    }

    @Test
    fun `Spring Boot's generated user does not exist`() {
        context.getBeanNamesForType(UserDetailsService::class.java).toList().shouldBeEmpty()
    }

    @Test
    fun `Spring Security's password check refuses everything`() {
        shouldThrow<ProviderNotFoundException> {
            authenticationManager.authenticate(UsernamePasswordAuthenticationToken("user", "password"))
        }
    }

    @Test
    fun `HTTP Basic is no way in`() {
        val basic = Base64.getEncoder().encodeToString("user:password".toByteArray())

        mockMvc
            .get("/api/v1/auth/session") { header(HttpHeaders.AUTHORIZATION, "Basic $basic") }
            .andExpect { status { isUnauthorized() } }
    }
}
