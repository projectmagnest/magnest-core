package io.projectmagnest.core.storage.application.port

import io.projectmagnest.core.storage.domain.DiskReading

/** Measures the disks saving depends on: the media folder's and, when the server can see it, the database's. */
fun interface DiskProbe {
    fun disks(): List<DiskReading>
}
