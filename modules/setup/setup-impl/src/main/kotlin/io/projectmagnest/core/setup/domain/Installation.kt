package io.projectmagnest.core.setup.domain

import java.time.Instant
import java.util.UUID

/** This server installation. There is exactly one; it is recorded on the very first start. */
data class Installation(
    val id: UUID,
    val firstStartedAt: Instant,
)
