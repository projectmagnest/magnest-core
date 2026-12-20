package io.projectmagnest.core.web

import com.fasterxml.jackson.annotation.JsonValue
import org.springframework.core.convert.converter.Converter
import org.springframework.core.convert.converter.ConverterFactory

/**
 * Reads enums in query and path parameters by their API value, as JSON does: generated enums have constants like
 * `DELETED("deleted")` with the value in a `@JsonValue` getter, while Spring would otherwise expect the constant's
 * name. Enums without a `@JsonValue` getter are read by name, as before. An unknown value fails the conversion,
 * which answers 400.
 */
class ApiEnumConverterFactory : ConverterFactory<String, Enum<*>> {
    override fun <T : Enum<*>> getConverter(targetType: Class<T>): Converter<String, T> {
        val valueOf =
            targetType.methods.firstOrNull {
                it.isAnnotationPresent(JsonValue::class.java) &&
                    it.parameterCount == 0
            }
        val byText: Map<String, T> =
            targetType.enumConstants.associateBy { constant ->
                valueOf?.invoke(constant)?.toString()
                    ?: constant.name
            }
        return Converter { text ->
            byText[text] ?: throw IllegalArgumentException("Unexpected value '$text' for ${targetType.simpleName}")
        }
    }
}
