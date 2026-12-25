package io.projectmagnest.core.updates.domain

import java.time.Instant

/** A published Magnest release from GitHub's list, with its notes as written by the Release workflow. */
data class Release(
    val version: Version,
    val publishedAt: Instant?,
    val notes: String,
)
