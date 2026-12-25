package io.projectmagnest.core.auth.api

/**
 * A permission of an app or extension token (CORE-AUTH-7, CORE-AUTH-13). Each app may ask only for the permissions
 * meant for it (the browser extension: [COLLECTIONS_READ] and [IMAGES_WRITE]). Admin features, the password, the
 * second factor and devices are never available to tokens, also not for admins. The order of the entries is the order
 * in which the connect page lists them.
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

    /** See the user's own library, collections, images with their files and previews, and the trash (CORE-AUTH-13). */
    LIBRARY_READ("library:read"),

    /**
     * Change the user's own library: edit, sort into collections, compress, move to the trash, restore, delete forever
     * and empty the trash (CORE-AUTH-13).
     */
    LIBRARY_WRITE("library:write"),
    ;

    companion object {
        fun fromValue(value: String): AppScope? = entries.firstOrNull { it.value == value }
    }
}
