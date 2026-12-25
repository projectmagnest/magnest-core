package io.projectmagnest.updater

/**
 * The little JSON the updater reads and writes: request bodies, its state file, a copy's manifest and Docker's
 * output. Strict: anything that is not JSON is refused with [JsonException]. Numbers are kept as their text.
 */
object Json {
    fun parse(text: String): Any? = Reader(text).readDocument()

    fun write(value: Any?): String = StringBuilder().also { append(it, value) }.toString()

    private fun append(
        out: StringBuilder,
        value: Any?,
    ) {
        when (value) {
            null -> {
                out.append("null")
            }

            is Boolean -> {
                out.append(value)
            }

            is Number -> {
                out.append(value)
            }

            is String -> {
                appendString(out, value)
            }

            is Map<*, *> -> {
                appendAll(out, value.entries, '{', '}') { entry ->
                    appendString(out, entry.key.toString())
                    out.append(':')
                    append(out, entry.value)
                }
            }

            is Iterable<*> -> {
                appendAll(out, value, '[', ']') { append(out, it) }
            }

            else -> {
                appendString(out, value.toString())
            }
        }
    }

    private fun <T> appendAll(
        out: StringBuilder,
        items: Iterable<T>,
        open: Char,
        close: Char,
        each: (T) -> Unit,
    ) {
        out.append(open)
        items.forEachIndexed { index, item ->
            if (index > 0) out.append(',')
            each(item)
        }
        out.append(close)
    }

    private fun appendString(
        out: StringBuilder,
        text: String,
    ) {
        out.append('"')
        text.forEach { c ->
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c < ' ' -> out.append("\\u%04x".format(c.code))
                else -> out.append(c)
            }
        }
        out.append('"')
    }

    private class Reader(
        private val text: String,
    ) {
        private var at = 0

        fun readDocument(): Any? {
            val value = readValue(depth = 0)
            skipSpace()
            if (at != text.length) fail("text after the value")
            return value
        }

        private fun readValue(depth: Int): Any? {
            if (depth > MAX_DEPTH) fail("nested too deeply")
            skipSpace()
            return when (peek()) {
                '{' -> readObject(depth)
                '[' -> readArray(depth)
                '"' -> readString()
                else -> readWord()
            }
        }

        private fun readObject(depth: Int): Map<String, Any?> {
            val result = LinkedHashMap<String, Any?>()
            at++
            skipSpace()
            if (peek() == '}') return result.also { at++ }
            while (true) {
                skipSpace()
                if (peek() != '"') fail("a name")
                val name = readString()
                skipSpace()
                expect(':')
                if (result.containsKey(name)) fail("each name once")
                result[name] = readValue(depth + 1)
                skipSpace()
                if (peek() == ',') at++ else break
            }
            expect('}')
            return result
        }

        private fun readArray(depth: Int): List<Any?> {
            val result = ArrayList<Any?>()
            at++
            skipSpace()
            if (peek() == ']') return result.also { at++ }
            do {
                result += readValue(depth + 1)
                skipSpace()
                val more = peek() == ','
                if (more) at++
            } while (more)
            expect(']')
            return result
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                val c = peek().also { at++ }
                when {
                    c == '"' -> return out.toString()
                    c == '\\' -> out.append(readEscape())
                    c < ' ' -> fail("a control character in a string")
                    else -> out.append(c)
                }
            }
        }

        private fun readEscape(): Char =
            when (val c = peek().also { at++ }) {
                '"', '\\', '/' -> {
                    c
                }

                'b' -> {
                    '\b'
                }

                'f' -> {
                    '\u000c'
                }

                'n' -> {
                    '\n'
                }

                'r' -> {
                    '\r'
                }

                't' -> {
                    '\t'
                }

                'u' -> {
                    if (at + HEX_DIGITS > text.length) fail("a \\u escape")
                    val code = text.substring(at, at + HEX_DIGITS).toIntOrNull(HEX) ?: fail("a \\u escape")
                    at += HEX_DIGITS
                    code.toChar()
                }

                else -> {
                    fail("an escape")
                }
            }

        /** true, false, null or a number (kept as its text). */
        private fun readWord(): Any? {
            WORDS.entries.firstOrNull { text.startsWith(it.key, at) }?.let {
                at += it.key.length
                return it.value
            }
            val match = NUMBER.matchAt(text, at) ?: fail("a value")
            at += match.value.length
            return match.value
        }

        private fun skipSpace() {
            while (at < text.length && text[at] in " \t\r\n") at++
        }

        private fun peek(): Char = if (at < text.length) text[at] else fail("more text")

        private fun expect(c: Char) {
            if (peek() != c) fail("'$c'")
            at++
        }

        private fun fail(expected: String): Nothing = throw JsonException("Expected $expected at $at")
    }

    private const val MAX_DEPTH = 32
    private const val HEX = 16
    private const val HEX_DIGITS = 4
    private val WORDS = mapOf("true" to true, "false" to false, "null" to null)
    private val NUMBER = Regex("""-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?""")
}

class JsonException(
    message: String,
) : IllegalArgumentException(message)

/** Reads a JSON object's fields, refusing other types. The parser makes objects with string keys only. */
fun Any?.asObject(): Map<String, Any?> {
    val map = this as? Map<*, *> ?: throw JsonException("Expected an object")
    return map.entries.associate { (key, value) ->
        (key as? String ?: throw JsonException("Expected an object")) to
            value
    }
}

fun Map<String, Any?>.string(name: String): String? = this[name] as? String

fun Map<String, Any?>.strings(name: String): List<String> =
    (this[name] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
