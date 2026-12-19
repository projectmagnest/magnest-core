package io.projectmagnest.core.setup.application.port

import io.projectmagnest.core.setup.domain.Installation

/** Stores the single [Installation] row. */
interface InstallationRepository {
    fun find(): Installation?

    /** Saves [installation] unless one exists already. Returns the stored one; safe when called concurrently. */
    fun saveIfAbsent(installation: Installation): Installation
}
