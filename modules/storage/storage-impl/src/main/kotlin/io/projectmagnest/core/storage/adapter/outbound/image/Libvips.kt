package io.projectmagnest.core.storage.adapter.outbound.image

import app.photofox.vipsffm.Vips
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path

/**
 * The native image library libvips (through vips-ffm). Started once when the server starts; without it the server
 * refuses to start ([LibvipsUnavailableException]), because images could not be saved.
 */
object Libvips {
    private val log = LoggerFactory.getLogger(Libvips::class.java)

    /** Folders where Homebrew puts libvips on a Mac; the JVM does not search them by itself. */
    private val MAC_LIBRARY_FOLDERS = listOf(Path.of("/opt/homebrew/lib"), Path.of("/usr/local/lib"))
    private val MAC_LIBRARIES =
        mapOf("vips" to "libvips.42.dylib", "glib" to "libglib-2.0.0.dylib", "gobject" to "libgobject-2.0.0.dylib")

    @Volatile
    private var started = false

    @Synchronized
    fun start() {
        if (started) return
        try {
            pointToMacLibraries()
            Vips.init()
            // A server reads every file once: caching operations would only keep memory and open files.
            Vips.disableOperationCache()
        } catch (e: LinkageError) {
            throw LibvipsUnavailableException(e)
        }
        started = true
        log.info("Image library libvips is ready")
    }

    private fun pointToMacLibraries() {
        val needed = System.getProperty("os.name").startsWith("Mac") && System.getProperty(property("vips")) == null
        val folder =
            MAC_LIBRARY_FOLDERS
                .takeIf { needed }
                ?.firstOrNull { dir -> MAC_LIBRARIES.values.all { Files.exists(dir.resolve(it)) } }
        folder?.let { dir ->
            MAC_LIBRARIES.forEach { (name, file) -> System.setProperty(property(name), dir.resolve(file).toString()) }
        }
    }

    private fun property(library: String) = "vipsffm.libpath.$library.override"
}

/** libvips is not installed or cannot be loaded. The server must not start. */
class LibvipsUnavailableException(
    cause: Throwable,
) : IllegalStateException("The image library libvips cannot be loaded: ${cause.message}", cause)
