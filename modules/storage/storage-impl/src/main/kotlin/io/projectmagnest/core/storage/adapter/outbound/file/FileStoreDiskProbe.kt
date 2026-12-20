package io.projectmagnest.core.storage.adapter.outbound.file

import io.projectmagnest.core.storage.application.port.DiskProbe
import io.projectmagnest.core.storage.domain.DiskReading
import java.nio.file.Files
import java.nio.file.Path

/** Free space as the operating system reports it for each folder's disk (space this process may use). */
class FileStoreDiskProbe(
    private val folders: List<Path>,
) : DiskProbe {
    override fun disks(): List<DiskReading> =
        folders.map { folder ->
            val store = Files.getFileStore(folder)
            DiskReading(freeBytes = store.usableSpace, totalBytes = store.totalSpace)
        }
}
