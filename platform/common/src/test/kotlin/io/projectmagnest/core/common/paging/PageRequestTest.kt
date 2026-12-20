package io.projectmagnest.core.common.paging

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class PageRequestTest {
    @Test
    fun `starts at the beginning with 50 items when nothing is given`() {
        val request = PageRequest.of(null, null)

        request.limit shouldBe 50
        request.after shouldBe null
    }

    @ParameterizedTest
    @ValueSource(ints = [1, 50, 100])
    fun `accepts limits from 1 to 100`(limit: Int) {
        PageRequest.of(limit, null).limit shouldBe limit
    }

    @ParameterizedTest
    @ValueSource(ints = [0, -1, 101, Int.MAX_VALUE, Int.MIN_VALUE])
    fun `refuses other limits`(limit: Int) {
        shouldThrow<InvalidPageRequestException> { PageRequest.of(limit, null) }.code shouldBe "paging.limit-invalid"
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "v2.abc.def", "abc", "v1.ab cd", "v1.a/b", "v1.a+b", "v1.a=b"])
    fun `refuses text that cannot be a cursor`(after: String) {
        shouldThrow<InvalidPageRequestException> { PageRequest.of(null, after) }.code shouldBe "paging.cursor-invalid"
    }

    @Test
    fun `refuses a cursor that is too long before decoding it`() {
        val long = "v1." + "a".repeat(PageCursor.MAX_LENGTH)

        shouldThrow<InvalidPageRequestException> { PageRequest.of(null, long) }.code shouldBe "paging.cursor-invalid"
    }

    @Test
    fun `keeps a cursor made by the codec`() {
        val cursor = CursorCodec.encode(CursorCodec.fingerprint(listOf("list")), listOf("Anna", "42"))

        PageRequest.of(10, cursor.value).after shouldBe cursor
    }

    @Test
    fun `never shows the cursor in its text form`() {
        val cursor = CursorCodec.encode("fp", listOf("Anna"))

        PageRequest.of(10, cursor.value).toString() shouldNotBe cursor.value
        cursor.toString() shouldBe "PageCursor"
    }

    @Test
    fun `maps the items of a page and keeps its position`() {
        val next = CursorCodec.encode("fp", listOf("x"))

        Page(listOf(1, 2), next).map { it * 2 } shouldBe Page(listOf(2, 4), next)
        Page.empty<Int>().next shouldBe null
    }
}
