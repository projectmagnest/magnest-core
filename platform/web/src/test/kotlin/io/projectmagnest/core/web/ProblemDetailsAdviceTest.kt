package io.projectmagnest.core.web

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.common.error.BadRequestException
import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.common.error.ServerFaultException
import io.projectmagnest.core.common.error.TooManyAttemptsException
import io.projectmagnest.core.common.error.UnauthenticatedException
import org.junit.jupiter.api.Test
import java.time.Duration

class ProblemDetailsAdviceTest {
    private val advice = ProblemDetailsAdvice()

    @Test
    fun `maps a not found error to 404 with its code`() {
        val response = advice.handle(NotFoundException("users.not-found", "No such user"))

        response.statusCode.value() shouldBe 404
        response.body!!.properties?.get("code") shouldBe "users.not-found"
        response.body!!.type.toString() shouldBe "about:blank"
    }

    @Test
    fun `maps a bad request to 400 with its code`() {
        val response = advice.handle(BadRequestException("paging.cursor-invalid", "Not this list's cursor"))

        response.statusCode.value() shouldBe 400
        response.body!!.properties?.get("code") shouldBe "paging.cursor-invalid"
    }

    @Test
    fun `maps a conflict to 409`() {
        advice.handle(ConflictException("users.username-taken", "Taken")).statusCode.value() shouldBe 409
    }

    @Test
    fun `maps a failed sign-in to 401`() {
        val response = advice.handle(UnauthenticatedException("auth.wrong-login", "Wrong login"))

        response.statusCode.value() shouldBe 401
        response.body!!.properties?.get("code") shouldBe "auth.wrong-login"
    }

    @Test
    fun `maps a server fault to 500 with its code`() {
        val response = advice.handle(ServerFaultException("auth.second-factor-unreadable", "Cannot read"))

        response.statusCode.value() shouldBe 500
        response.body!!.properties?.get("code") shouldBe "auth.second-factor-unreadable"
    }

    @Test
    fun `tells how long to wait after too many attempts`() {
        val response =
            advice.handle(TooManyAttemptsException("setup.too-many-attempts", "Wait", Duration.ofSeconds(30)))

        response.statusCode.value() shouldBe 429
        response.headers.getFirst("Retry-After") shouldBe "30"
        response.body!!.properties?.get("retryAfterSeconds") shouldBe 30L
    }

    @Test
    fun `a conflict that ends by itself tells when to ask again, other conflicts do not`() {
        val busy = advice.handle(ConflictException("content.upload-in-progress", "Busy", Duration.ofSeconds(5)))
        val taken = advice.handle(ConflictException("users.username-taken", "Taken"))

        busy.statusCode.value() shouldBe 409
        busy.headers.getFirst("Retry-After") shouldBe "5"
        busy.body!!.properties?.get("retryAfterSeconds") shouldBe 5L
        taken.headers.getFirst("Retry-After") shouldBe null
    }

    @Test
    fun `rounds the wait up to whole seconds`() {
        val response =
            advice.handle(TooManyAttemptsException("setup.too-many-attempts", "Wait", Duration.ofMillis(29_001)))

        response.headers.getFirst("Retry-After") shouldBe "30"
    }
}
