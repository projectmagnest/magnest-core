package io.projectmagnest.core.testing

import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles

/**
 * Component test: the Spring context of ONE module (its `@SpringBootConfiguration` lives in the module's
 * componentTest source set), real PostgreSQL in Docker, HTTP through MockMvc.
 *
 * Other modules are not on the classpath. If the module calls another context's -api facade, provide a
 * fake as a `@TestConfiguration` bean (preferred) or a `@MockkBean`.
 *
 * See platform/testing/docs/test-levels.md.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@SpringBootTest(properties = ["magnest.installation-type=home"])
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresTestcontainerConfiguration::class, ComponentTestSecurityConfiguration::class)
annotation class ComponentTest
