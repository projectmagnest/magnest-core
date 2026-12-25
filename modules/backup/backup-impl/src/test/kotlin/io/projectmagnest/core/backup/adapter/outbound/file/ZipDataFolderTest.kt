package io.projectmagnest.core.backup.adapter.outbound.file

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Tag("CORE-UPD-8")
class ZipDataFolderTest {
    @TempDir
    lateinit var folder: Path

    private val data by lazy { ZipDataFolder(folder) }

    @Test
    fun `puts back the keys as they were and keeps files that are not in the copy`() {
        Files.writeString(folder.resolve("secret.key"), "secret v1")
        Files.writeString(folder.resolve("identity.key"), "identity v1")
        val copy = ByteArrayOutputStream().also(data::archive).toByteArray()
        data.sizeBytes() shouldBe 20

        Files.writeString(folder.resolve("secret.key"), "secret v2")
        Files.delete(folder.resolve("identity.key"))
        Files.writeString(folder.resolve("recovery.key"), "added by a newer version")
        data.restore(copy.inputStream())

        Files.readString(folder.resolve("secret.key")) shouldBe "secret v1"
        Files.readString(folder.resolve("identity.key")) shouldBe "identity v1"
        Files.readString(folder.resolve("recovery.key")) shouldBe "added by a newer version"
        PosixFilePermissions.toString(Files.getPosixFilePermissions(folder.resolve("secret.key"))) shouldBe "rw-------"
        Files.list(folder).use { paths -> paths.map { it.fileName.toString() }.toList().sorted() } shouldBe
            listOf("identity.key", "recovery.key", "secret.key")
    }

    @Test
    fun `leaves out temporary files of the key stores`() {
        Files.writeString(folder.resolve("secret.key"), "secret")
        Files.writeString(folder.resolve(".secret.key123.tmp"), "half")

        data.sizeBytes() shouldBe 6
    }

    @Test
    fun `refuses a file outside the data folder`() {
        val evil =
            ByteArrayOutputStream().also { bytes ->
                ZipOutputStream(bytes).use { zip ->
                    zip.putNextEntry(ZipEntry("../outside"))
                    zip.write(1)
                    zip.closeEntry()
                }
            }

        shouldThrow<IOException> { data.restore(evil.toByteArray().inputStream()) }
        Files.exists(folder.resolveSibling("outside")) shouldBe false
    }
}
