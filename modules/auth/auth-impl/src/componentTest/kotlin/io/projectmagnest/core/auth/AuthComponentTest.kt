package io.projectmagnest.core.auth

import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles

/**
 * Like `@ComponentTest`, but with the module's real `SecurityConfiguration` instead of the component-test
 * security: the auth module owns the security rules, so its tests check the real ones.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@SpringBootTest(properties = ["magnest.installation-type=home"])
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresTestcontainerConfiguration::class)
annotation class AuthComponentTest
