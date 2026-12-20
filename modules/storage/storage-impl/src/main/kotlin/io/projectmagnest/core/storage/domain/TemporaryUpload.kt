package io.projectmagnest.core.storage.domain

import java.nio.file.Path
import java.util.UUID

/** A received upload in the temporary folder, waiting to be stored or thrown away. */
data class TemporaryUpload(
    val token: UUID,
    val path: Path,
    val sha256: String,
    val size: Long,
)
