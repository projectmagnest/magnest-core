package io.projectmagnest.core.content.config

import io.projectmagnest.core.auth.api.AppScope
import io.projectmagnest.core.auth.api.AppScope.COLLECTIONS_READ
import io.projectmagnest.core.auth.api.AppScope.IMAGES_WRITE
import io.projectmagnest.core.auth.api.AppScope.LIBRARY_READ
import io.projectmagnest.core.auth.api.AppScope.LIBRARY_WRITE
import io.projectmagnest.core.auth.api.AppTokenEndpoint
import io.projectmagnest.core.auth.api.AppTokenEndpoints
import io.projectmagnest.core.openapi.content.api.CollectionsApi
import io.projectmagnest.core.openapi.content.api.CompressionApi
import io.projectmagnest.core.openapi.content.api.HiddenCollectionsApi
import io.projectmagnest.core.openapi.content.api.ImagesApi
import io.projectmagnest.core.openapi.content.api.ItemsApi
import io.projectmagnest.core.openapi.content.api.LibraryApi
import io.projectmagnest.core.openapi.content.api.SectionsApi
import io.projectmagnest.core.openapi.content.api.TrashApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * What apps and browser extensions may call with their token. Everything else of content stays closed to them.
 *
 * - `collections:read` and `images:write` (CORE-AUTH-7, the browser extension): the collections list for "Save to",
 *   saving images with creating a collection on the way, and the save popup's options (EXT-IMG-1 to 4, CORE-IMG-14);
 *   since API 1.5.0 also a collection's sections, for the "Section" choice (CORE-SEC-9).
 * - `library:read` and `library:write` (CORE-AUTH-13, the Android app): the user's own library, collections, item
 *   view, files, previews, downloads, compression and trash (MOB-LIB), and since API 1.5.0 sections
 *   (MOB-LIB-14) and hiding collections (MOB-LIB-15). Every one of these answers someone else's
 *   item or collection like one that does not exist, for tokens as for the web app.
 *
 * Each operation's description in content.yaml names its permission ("Apps: token permission …"), and the table in
 * modules/auth/docs/app-tokens.md lists them with their stories; `AndroidAppIntegrationTest` checks spec and list.
 */
@Configuration(proxyBeanMethods = false)
class ContentAppTokenEndpoints {
    @Bean
    fun contentEndpointsForApps() =
        AppTokenEndpoints(
            listOf(
                // The browser extension's save popup (CORE-AUTH-7; EXT-IMG-1 to 4; CORE-IMG-14, 16).
                CollectionsApi.PATH_LIST_COLLECTION_NAMES.open("GET", COLLECTIONS_READ),
                CollectionsApi.PATH_CREATE_COLLECTION.open("POST", IMAGES_WRITE),
                ImagesApi.PATH_UPLOAD_IMAGE.open("POST", IMAGES_WRITE),
                ImagesApi.PATH_GET_IMAGE_LIMITS.open("GET", IMAGES_WRITE),
                ImagesApi.PATH_GET_SAVE_OPTIONS.open("GET", IMAGES_WRITE),
                ImagesApi.PATH_GET_DISK_SPACE.open("GET", IMAGES_WRITE),
                SectionsApi.PATH_LIST_SECTIONS.open("GET", COLLECTIONS_READ), // CORE-SEC-9, EXT-IMG-2
                // library:read (CORE-AUTH-13): reading only, also the two POSTs that only count or estimate.
                CollectionsApi.PATH_LIST_COLLECTION_NAMES.open("GET", LIBRARY_READ), // MOB-IMG-2, MOB-LIB-9
                LibraryApi.PATH_LIST_LIBRARY.open("GET", LIBRARY_READ), // MOB-LIB-2
                LibraryApi.PATH_LIST_UNSORTED.open("GET", LIBRARY_READ), // MOB-LIB-5, 7
                LibraryApi.PATH_COUNT_LIBRARY.open("GET", LIBRARY_READ), // MOB-LIB-5, 7
                CollectionsApi.PATH_LIST_COLLECTIONS.open("GET", LIBRARY_READ), // MOB-LIB-5
                CollectionsApi.PATH_GET_COLLECTION.open("GET", LIBRARY_READ), // MOB-LIB-6
                CollectionsApi.PATH_LIST_COLLECTION_ITEMS.open("GET", LIBRARY_READ), // MOB-LIB-6, 14
                HiddenCollectionsApi.PATH_CHECK_COLLECTION_TRASH.open("GET", LIBRARY_READ), // MOB-LIB-15
                SectionsApi.PATH_LIST_SECTIONS.open("GET", LIBRARY_READ), // MOB-LIB-14, MOB-IMG-2
                SectionsApi.PATH_GET_SECTION.open("GET", LIBRARY_READ), // MOB-LIB-14
                SectionsApi.PATH_LIST_SECTION_ITEMS.open("GET", LIBRARY_READ), // MOB-LIB-14
                ItemsApi.PATH_GET_ITEM.open("GET", LIBRARY_READ), // MOB-LIB-7, 8
                ItemsApi.PATH_GET_ITEM_FILE.open("GET", LIBRARY_READ), // MOB-LIB-7, 10
                ItemsApi.PATH_GET_ITEM_PREVIEW.open("GET", LIBRARY_READ), // MOB-LIB-2, 7
                ItemsApi.PATH_DOWNLOAD_ITEM.open("GET", LIBRARY_READ), // MOB-LIB-10
                ItemsApi.PATH_COUNT_ITEMS_IN_COLLECTIONS.open("POST", LIBRARY_READ), // MOB-LIB-4
                CompressionApi.PATH_ESTIMATE_COMPRESSION.open("POST", LIBRARY_READ), // MOB-LIB-11
                CompressionApi.PATH_LIST_OPEN_COMPRESSION_RUNS.open("GET", LIBRARY_READ), // MOB-LIB-11
                CompressionApi.PATH_GET_COMPRESSION_RUN.open("GET", LIBRARY_READ), // MOB-LIB-11
                TrashApi.PATH_GET_TRASH_SUMMARY.open("GET", LIBRARY_READ), // MOB-LIB-12
                TrashApi.PATH_LIST_TRASHED_IMAGES.open("GET", LIBRARY_READ), // MOB-LIB-12
                TrashApi.PATH_LIST_TRASHED_COLLECTIONS.open("GET", LIBRARY_READ), // MOB-LIB-12
                TrashApi.PATH_GET_TRASHED_IMAGE.open("GET", LIBRARY_READ), // MOB-LIB-12
                TrashApi.PATH_GET_TRASHED_IMAGE_PREVIEW.open("GET", LIBRARY_READ), // MOB-LIB-12
                // library:write (CORE-AUTH-13): every change to the user's own library, collections and trash.
                CollectionsApi.PATH_CREATE_COLLECTION.open("POST", LIBRARY_WRITE), // MOB-LIB-6, 9
                CollectionsApi.PATH_UPDATE_COLLECTION.open("PUT", LIBRARY_WRITE), // MOB-LIB-6
                CollectionsApi.PATH_TRASH_COLLECTION.open("DELETE", LIBRARY_WRITE), // MOB-LIB-6
                CollectionsApi.PATH_RESTORE_COLLECTION.open("POST", LIBRARY_WRITE), // MOB-LIB-6, 12
                CollectionsApi.PATH_ADD_TO_COLLECTION.open("POST", LIBRARY_WRITE), // MOB-LIB-4, 9
                CollectionsApi.PATH_REMOVE_FROM_COLLECTION.open("POST", LIBRARY_WRITE), // MOB-LIB-4, 9
                HiddenCollectionsApi.PATH_HIDE_COLLECTION.open("PUT", LIBRARY_WRITE), // MOB-LIB-15
                HiddenCollectionsApi.PATH_SHOW_COLLECTION.open("DELETE", LIBRARY_WRITE), // MOB-LIB-15
                SectionsApi.PATH_CREATE_SECTION.open("POST", LIBRARY_WRITE), // MOB-LIB-14
                SectionsApi.PATH_RENAME_SECTION.open("PUT", LIBRARY_WRITE), // MOB-LIB-14
                SectionsApi.PATH_DELETE_SECTION.open("DELETE", LIBRARY_WRITE), // MOB-LIB-14
                SectionsApi.PATH_RESTORE_SECTION.open("POST", LIBRARY_WRITE), // MOB-LIB-14
                SectionsApi.PATH_MOVE_TO_SECTIONS.open("POST", LIBRARY_WRITE), // MOB-LIB-14
                ItemsApi.PATH_UPDATE_ITEM_DETAILS.open("PUT", LIBRARY_WRITE), // MOB-LIB-9
                ItemsApi.PATH_TRASH_ITEMS.open("POST", LIBRARY_WRITE), // MOB-LIB-4, 12
                ItemsApi.PATH_RESTORE_ITEMS.open("POST", LIBRARY_WRITE), // MOB-LIB-4, 12
                CompressionApi.PATH_KEEP_ORIGINAL.open("PUT", LIBRARY_WRITE), // MOB-LIB-11
                CompressionApi.PATH_COMPRESS_ITEM.open("POST", LIBRARY_WRITE), // MOB-LIB-11
                CompressionApi.PATH_START_COMPRESSION_RUN.open("POST", LIBRARY_WRITE), // MOB-LIB-11
                CompressionApi.PATH_MARK_COMPRESSION_RUN_SEEN.open("POST", LIBRARY_WRITE), // MOB-LIB-11
                TrashApi.PATH_DELETE_IMAGES_FOREVER.open("POST", LIBRARY_WRITE), // MOB-LIB-12
                TrashApi.PATH_DELETE_COLLECTION_FOREVER.open("DELETE", LIBRARY_WRITE), // MOB-LIB-12
                TrashApi.PATH_EMPTY_TRASH.open("POST", LIBRARY_WRITE), // MOB-LIB-12
            ),
        )

    private fun String.open(
        method: String,
        scope: AppScope,
    ) = AppTokenEndpoint(this, method, scope)
}
