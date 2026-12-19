package io.projectmagnest.core.web

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.NotFoundException
import org.junit.jupiter.api.Test

class ProblemDetailsAdviceTest {
    private val advice = ProblemDetailsAdvice()

    @Test
    fun `maps a not found error to 404 with its code`() {
        val problem = advice.handle(NotFoundException("users.not-found", "No such user"))

        problem.status shouldBe 404
        problem.properties?.get("code") shouldBe "users.not-found"
    }

    @Test
    fun `maps a conflict to 409`() {
        advice.handle(ConflictException("users.username-taken", "Taken")).status shouldBe 409
    }
}
