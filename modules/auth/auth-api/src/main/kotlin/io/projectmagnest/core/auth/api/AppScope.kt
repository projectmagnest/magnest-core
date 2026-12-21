package io.projectmagnest.core.auth.api

/**
 * A permission of an app or extension token (CORE-AUTH-7). There are exactly two; admin features are never
 * available to tokens, also not for admins.
 *
 * @property value the name in the API and in the connect request, e.g. `collections:read`.
 */
enum class AppScope(
    val value: String,
) {
    /** See the user's collections. */
    COLLECTIONS_READ("collections:read"),

    /** Save images to the library, including creating a collection from the save popup. */
    IMAGES_WRITE("images:write"),
    ;

    companion object {
        fun fromValue(value: String): AppScope? = entries.firstOrNull { it.value == value }
    }
}
