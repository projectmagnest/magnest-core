package io.projectmagnest.core.common.paging

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import java.util.Base64
import kotlin.random.Random

class CursorCodecTest {
    private val fingerprint = CursorCodec.fingerprint(listOf("admin-users", "lower(display_name) ASC", "id ASC"))

    @Test
    fun `gives back exactly the values it encoded`() {
        val values = listOf("Ärger 😀 . / + = %", "", "1734700000123456", "0b9e2c7c-0000-4000-8000-000000000001")

        val cursor = CursorCodec.encode(fingerprint, values)

        cursor.value shouldStartWith "v1."
        PageCursor.parse(cursor.value) shouldBe cursor
        CursorCodec.decode(cursor, fingerprint, values.size) shouldBe values
    }

    @Test
    fun `makes the same fingerprint for the same parts only`() {
        CursorCodec.fingerprint(listOf("a", "b")) shouldBe CursorCodec.fingerprint(listOf("a", "b"))
        CursorCodec.fingerprint(listOf("ab", "c")) shouldNotBe CursorCodec.fingerprint(listOf("a", "bc"))
        CursorCodec.fingerprint(listOf("users", "q=ann")) shouldNotBe CursorCodec.fingerprint(listOf("users", "q=anna"))
    }

    @Test
    fun `refuses a cursor of another list, sort or filter`() {
        val cursor = CursorCodec.encode(fingerprint, listOf("Anna", "1"))
        val other = CursorCodec.fingerprint(listOf("admin-users", "q=ann"))

        shouldThrow<InvalidPageRequestException> { CursorCodec.decode(cursor, other, 2) }.code shouldBe
            "paging.cursor-invalid"
    }

    @Test
    fun `refuses a cursor with another number of values`() {
        val cursor = CursorCodec.encode(fingerprint, listOf("Anna", "1"))

        shouldThrow<InvalidPageRequestException> { CursorCodec.decode(cursor, fingerprint, 3) }
        shouldThrow<InvalidPageRequestException> { CursorCodec.decode(cursor, fingerprint, 1) }
    }

    @Test
    fun `refuses values in another Base64 form than its own`() {
        val padded = "v1.$fingerprint." + Base64.getUrlEncoder().encodeToString("ab".toByteArray())
        val nonCanonical = "v1.$fingerprint.YR" // decodes to "a", but "a" is written as "YQ"

        listOf(padded, nonCanonical).forEach { text ->
            val cursor = PageCursor.parse(text)
            if (cursor != null) shouldThrow<InvalidPageRequestException> { CursorCodec.decode(cursor, fingerprint, 1) }
        }
    }

    @Test
    fun `refuses values that are not UTF-8`() {
        val bytes = byteArrayOf(0xC3.toByte(), 0x28)
        val text = "v1.$fingerprint." + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        shouldThrow<InvalidPageRequestException> { CursorCodec.decode(PageCursor.parse(text)!!, fingerprint, 1) }
    }

    @Test
    fun `refuses to write a cursor longer than the limit`() {
        shouldThrow<IllegalStateException> {
            CursorCodec.encode(
                fingerprint,
                listOf("x".repeat(PageCursor.MAX_LENGTH)),
            )
        }
    }

    @Test
    fun `answers only with cursor-invalid to random and mutated input`() {
        val random = Random(20261220)
        val valid = CursorCodec.encode(fingerprint, listOf("Anna Smith", "0b9e2c7c-0000-4000-8000-000000000001")).value
        val alphabet = "ABCabc019_-.=+/ v1😀"
        repeat(FUZZ_ROUNDS) { round ->
            val text =
                when (round % 3) {
                    0 -> String(CharArray(random.nextInt(0, 80)) { alphabet[random.nextInt(alphabet.length)] })
                    1 -> valid.mutated(random)
                    else -> "v1." + Base64.getUrlEncoder().withoutPadding().encodeToString(random.nextBytes(40))
                }
            try {
                val request = PageRequest.of(null, text)
                CursorCodec.decode(request.after!!, fingerprint, 2)
            } catch (_: InvalidPageRequestException) {
                // The only allowed failure.
            }
        }
    }

    private fun String.mutated(random: Random): String {
        val chars = toCharArray()
        val position = random.nextInt(chars.size)
        chars[position] = "ABCxyz019_-.".random(random)
        return String(chars).let { if (random.nextBoolean()) it.dropLast(random.nextInt(1, 4)) else it }
    }

    private companion object {
        const val FUZZ_ROUNDS = 10_000
    }
}
