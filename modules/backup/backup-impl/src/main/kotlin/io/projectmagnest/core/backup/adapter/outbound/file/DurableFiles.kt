package io.projectmagnest.core.backup.adapter.outbound.file

import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.HexFormat

/** File helpers for copies that must survive a power loss. */
internal object DurableFiles {
    fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(Files.newInputStream(path), digest).use { it.transferTo(OutputStream.nullOutputStream()) }
        return HexFormat.of().formatHex(digest.digest())
    }

    /** Makes a rename in [folder] durable where the system allows it (Linux); elsewhere it is skipped. */
    fun syncFolder(folder: Path) {
        runCatching { FileChannel.open(folder, StandardOpenOption.READ).use { it.force(true) } }
    }
}
