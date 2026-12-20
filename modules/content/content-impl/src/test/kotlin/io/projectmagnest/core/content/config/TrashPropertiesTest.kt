package io.projectmagnest.core.content.config

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.boot.SpringApplication
import org.springframework.boot.WebApplicationType
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration

@Tag("CORE-TRASH-6")
class TrashPropertiesTest {
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(TrashProperties::class)
    class Settings

    private fun start(vararg args: String) =
        SpringApplication(Settings::class.java)
            .apply { setWebApplicationType(WebApplicationType.NONE) }
            .run(*args)

    @Test
    fun `30 days by default, any value from 2 to 90 is taken`() {
        start().use { it.getBean(TrashProperties::class.java).days shouldBe 30 }
        start("--magnest.trash.days=2").use { it.getBean(TrashProperties::class.java).period.days shouldBe 2 }
        start("--magnest.trash.days=90").use { it.getBean(TrashProperties::class.java).days shouldBe 90 }
    }

    @Test
    fun `outside 2 to 90 the server does not start and the log says what to correct`() {
        listOf("1", "91", "0").forEach { days ->
            val failure = shouldThrow<Exception> { start("--magnest.trash.days=$days") }
            val cause =
                generateSequence<Throwable>(
                    failure,
                ) { it.cause }.filterIsInstance<TrashDaysInvalidException>().first()
            cause.days shouldBe days.toInt()
            val analysis = TrashDaysFailureAnalyzer().analyze(failure)!!
            analysis.description shouldContain "MAGNEST_TRASH_DAYS"
            analysis.description shouldContain "is $days"
            analysis.action shouldContain "from 2 to 90"
        }
    }
}
