package io.projectmagnest.core.common.error

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class MagnestExceptionTest {
    @Test
    fun `keeps a code that starts with the context`() {
        NotFoundException("users.not-found", "No such user").code shouldBe "users.not-found"
    }

    @Test
    fun `rejects a code without a context prefix`() {
        shouldThrow<IllegalArgumentException> { ConflictException("taken", "Taken") }
    }
}
