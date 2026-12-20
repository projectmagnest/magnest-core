package io.projectmagnest.core.auth.config

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.projectmagnest.core.auth.AuthComponentTest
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

@AuthComponentTest
@Tag("CORE-AUTH-1")
class SecurityConfigurationComponentTest(
    @Autowired private val context: ApplicationContext,
    @Autowired private val authenticationManager: AuthenticationManager,
    @Autowired private val mockMvc: MockMvc,
) {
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
