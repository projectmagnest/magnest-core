package io.projectmagnest.updater

import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.time.Instant

/** Where an update is; written before every step, so that a restart continues from there (updater/docs/index.md). */
enum class Phase(
    val wire: String,
    /** Something runs: another download or switch is refused with 409. */
    val busy: Boolean = false,
) {
    IDLE("idle"),
    DOWNLOADING("downloading", busy = true),
    DOWNLOADED("downloaded"),
    FAILED("failed"),
    SWITCHING("switching", busy = true),
    WAITING("waiting", busy = true),
    SUCCEEDED("succeeded"),
    ROLLING_BACK("rolling-back", busy = true),
    ROLLED_BACK("rolled-back"),
    NOT_BACK("not-back"),
    INTERRUPTED("interrupted"),
    ;

    companion object {
        fun of(wire: String?) = entries.firstOrNull { it.wire == wire } ?: IDLE
    }
}

data class UpdaterState(
    val phase: Phase = Phase.IDLE,
    val runId: String? = null,
    val fromVersion: String? = null,
    val toVersion: String? = null,
    val copyId: String? = null,
    val errorCode: String? = null,
    val details: List<String> = emptyList(),
    val updatedAt: Instant? = null,
) {
    fun toJson(): String =
        Json.write(
            mapOf(
                "phase" to phase.wire,
                "runId" to runId,
                "fromVersion" to fromVersion,
                "toVersion" to toVersion,
                "copyId" to copyId,
                "errorCode" to errorCode,
                "details" to details,
                "updatedAt" to updatedAt?.toString(),
            ),
        )

    companion object {
        fun fromJson(text: String): UpdaterState {
            val json = Json.parse(text).asObject()
            return UpdaterState(
                phase = Phase.of(json.string("phase")),
                runId = json.string("runId"),
                fromVersion = json.string("fromVersion"),
                toVersion = json.string("toVersion"),
                copyId = json.string("copyId"),
                errorCode = json.string("errorCode"),
                details = json.strings("details"),
                updatedAt = json.string("updatedAt")?.let(Instant::parse),
            )
        }
    }
}

/** `state.json` in the volume `magnest-updater-state`, replaced as a whole: written, synced, then renamed. */
class StateStore(
    private val dir: Path,
) {
    private val file = dir.resolve("state.json")

    fun load(): UpdaterState =
        if (Files.exists(file)) {
            runCatching { UpdaterState.fromJson(Files.readString(file)) }.getOrElse { UpdaterState(Phase.INTERRUPTED) }
        } else {
            UpdaterState()
        }

    fun save(state: UpdaterState) = DurableFile.replace(file, state.toJson())
}

/** Writing a file so that after a power cut it is either the old or the new content, never half of it. */
object DurableFile {
    fun replace(
        file: Path,
        content: String,
        sameOwnerAs: Path? = null,
    ) {
        val dir = file.toAbsolutePath().parent
        val temp = dir.resolve(".${file.fileName}.tmp")
        Files.writeString(temp, content)
        FileChannel.open(temp, StandardOpenOption.WRITE).use { it.force(true) }
        sameOwnerAs?.let { copyOwner(it, temp) }
        Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        runCatching { FileChannel.open(dir, StandardOpenOption.READ).use { it.force(true) } }
    }

    /** Keeps the owner and permissions of [from], so that the admin can still edit `.env` without sudo. */
    private fun copyOwner(
        from: Path,
        to: Path,
    ) {
        if (!Files.exists(from)) return
        runCatching { Files.setPosixFilePermissions(to, Files.getPosixFilePermissions(from)) }
        runCatching {
            Files.setAttribute(to, "unix:uid", Files.getAttribute(from, "unix:uid"))
            Files.setAttribute(to, "unix:gid", Files.getAttribute(from, "unix:gid"))
        }
    }
}
