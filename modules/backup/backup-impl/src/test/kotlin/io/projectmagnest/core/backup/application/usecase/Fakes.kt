package io.projectmagnest.core.backup.application.usecase

import io.projectmagnest.core.backup.application.port.CopyStore
import io.projectmagnest.core.backup.application.port.DataFolder
import io.projectmagnest.core.backup.application.port.DatabaseCopier
import io.projectmagnest.core.backup.application.port.NewCopy
import io.projectmagnest.core.backup.domain.CopyFile
import io.projectmagnest.core.backup.domain.CopyId
import io.projectmagnest.core.backup.domain.CopyManifest
import io.projectmagnest.core.backup.domain.RestoreRequest
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

internal class FakeDatabase(
    var content: String = "database v1",
    var newestUpdate: String? = "202612240900",
) : DatabaseCopier {
    var size = 1000L
    var failDump = false
    var failRestore = false

    override fun sizeBytes() = size

    override fun newestUpdate() = newestUpdate

    override fun dump(target: OutputStream) {
        target.write(content.toByteArray())
        if (failDump) throw IOException("pg_dump failed")
    }

    override fun replaceWith(source: InputStream) {
        val copied = String(source.readAllBytes())
        if (failRestore) throw IOException("psql failed")
        content = copied
    }
}

internal class FakeDataFolder(
    var content: String = "keys v1",
) : DataFolder {
    override fun sizeBytes() = content.length.toLong()

    override fun archive(target: OutputStream) = target.write(content.toByteArray())

    override fun restore(source: InputStream) {
        content = String(source.readAllBytes())
    }
}

internal class InMemoryCopyStore : CopyStore {
    var free = Long.MAX_VALUE
    val copies = mutableMapOf<CopyId, Pair<CopyManifest, Map<String, ByteArray>>>()
    val unfinished = mutableSetOf<CopyId>()
    var request: RestoreRequest? = null
    var damaged = false

    /** Free space after this many bytes were written, to simulate a disk that fills up. */
    var freeAfterWrite: Long? = null

    override fun freeBytes() = free

    override fun complete() = copies.values.map { it.first }.sortedByDescending { it.id.value }

    override fun manifest(id: CopyId) = copies[id]?.first

    override fun begin(id: CopyId): NewCopy {
        unfinished += id
        val files = mutableMapOf<String, ByteArray>()
        return object : NewCopy {
            var committed = false

            override fun write(
                name: String,
                content: (OutputStream) -> Unit,
            ): CopyFile {
                val bytes = ByteArrayOutputStream()
                try {
                    content(bytes)
                } finally {
                    freeAfterWrite?.let { free = it }
                }
                files[name] = bytes.toByteArray()
                return CopyFile(name, bytes.size().toLong(), "sha-$name")
            }

            override fun commit(manifest: CopyManifest) {
                copies[id] = manifest to files.toMap()
                committed = true
            }

            override fun close() {
                unfinished -= id
            }
        }
    }

    override fun remove(id: CopyId) {
        copies -= id
    }

    var removedUnfinished = 0

    override fun removeUnfinished() {
        removedUnfinished++
    }

    override fun isIntact(manifest: CopyManifest) = !damaged

    override fun open(
        id: CopyId,
        file: String,
    ): InputStream = checkNotNull(copies[id]).second.getValue(file).inputStream()

    override fun restoreRequest() = request

    override fun removeRestoreRequest() {
        request = null
    }
}
