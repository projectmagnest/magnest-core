package io.projectmagnest.core.storage.api

import java.util.UUID

/** A file in storage. Several items, also of different users, may point to the same file (it is stored once). */
@JvmInline
value class StoredFileId(
    val value: UUID,
)
