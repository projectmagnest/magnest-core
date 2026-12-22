package io.projectmagnest.core.storage

import app.photofox.vipsffm.VImage
import app.photofox.vipsffm.Vips
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.projectmagnest.core.storage.api.CompressionDetails
import io.projectmagnest.core.storage.api.CompressionOutcome
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.api.StoredImage
import io.projectmagnest.core.storage.api.UploadLimits
import io.projectmagnest.core.storage.domain.ImageSniffer
import io.projectmagnest.core.storage.domain.SniffedFormat
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path

/** Saving images with the real libvips, media folder and database (CORE-IMG-3, 4, 5, 8, 9). */
@ComponentTest
@TestPropertySource(properties = ["magnest.images.max-file-size=1MB"])
class ImageUploadsComponentTest(
    @Autowired private val uploads: ImageUploads,
    @Autowired private val files: StoredFiles,
) {
    @ParameterizedTest
    @CsvSource(
        "rotated-with-place.jpg, JPEG, 40, 60, false",
        "small.png,              PNG,  30, 20, false",
        "still.webp,             WEBP, 30, 20, false",
        "still.gif,              GIF,  30, 20, false",
        "still.avif,             AVIF, 30, 20, false",
        "animated.gif,           GIF,  48, 32, true",
        "animated.webp,          WEBP, 48, 32, true",
        "animated.png,           PNG,  48, 32, true",
    )
    @Tag("CORE-IMG-4")
    fun `saves every supported format as it is, with previews`(
        fixture: String,
        format: ImageFormat,
        width: Int,
        height: Int,
        animated: Boolean,
    ) {
        val stored = save(fixture, SaveMode.ORIGINAL)

        stored.format shouldBe format
        stored.width shouldBe width
        stored.height shouldBe height
        stored.animated shouldBe animated
        bytesOf(stored, FileVariant.STORED) shouldBe fixtureBytes(fixture)
        stored.sha256 shouldBe stored.uploadSha256
        previewSize(stored, FileVariant.SMALL) shouldBe (width to height) // small images are not enlarged
        previewSize(stored, FileVariant.MEDIUM) shouldBe (width to height)
    }

    @Test
    @Tag("CORE-IMG-3")
    @Tag("CORE-IMG-8")
    @Tag("CORE-IMG-14")
    fun `compresses a large photo to WebP with the user's longest side and previews of 400 and 1200`() {
        val stored = save("large.jpg", SaveMode.COMPRESSED)

        stored.format shouldBe ImageFormat.WEBP
        (stored.width to stored.height) shouldBe (1024 to 683)
        stored.size shouldBeLessThan Files.size(fixture("large.jpg"))
        sniff(bytesOf(stored, FileVariant.STORED)) shouldBe SniffedFormat.Supported(ImageFormat.WEBP)
        stored.compression shouldBe CompressionDetails(1024, 95, 3000, 2000, Files.size(fixture("large.jpg")))
        previewSize(stored, FileVariant.SMALL) shouldBe (400 to 267)
        previewSize(stored, FileVariant.MEDIUM) shouldBe (1024 to 683) // not enlarged beyond the compressed file
        files.open(stored.id, FileVariant.ANIMATED).shouldBeNull()
    }

    @ParameterizedTest
    @CsvSource("1080, 90, 1080, 720", "1280, 100, 1280, 853")
    @Tag("CORE-IMG-14")
    fun `the size and quality come from the settings`(
        side: Int,
        quality: Int,
        width: Int,
        height: Int,
    ) {
        val stored = save("large.jpg", SaveMode.COMPRESSED, CompressionSettings(side, quality))

        (stored.width to stored.height) shouldBe (width to height)
        stored.compression?.quality shouldBe quality
    }

    @Test
    @Tag("CORE-IMG-14")
    fun `a very tall image keeps its short side readable`() {
        val stored = save("tall.jpg", SaveMode.COMPRESSED)

        (stored.width to stored.height) shouldBe (1024 to 3413)
        stored.compression?.originalWidth shouldBe 1200
        stored.compression?.originalHeight shouldBe 4000
    }

    @Test
    @Tag("CORE-COMP-3")
    @Tag("CORE-COMP-5")
    fun `compresses a stored original into a new file that keeps the fingerprint of the upload and its metadata`() {
        val original = save("rotated-with-place.jpg", SaveMode.ORIGINAL)

        val outcome = files.compress(original.id, SETTINGS).shouldBeInstanceOf<CompressionOutcome.Compressed>()

        val compressed = outcome.image
        compressed.id shouldNotBe original.id
        compressed.format shouldBe ImageFormat.WEBP
        (compressed.width to compressed.height) shouldBe (40 to 60)
        compressed.uploadSha256 shouldBe original.sha256
        compressed.compression shouldBe CompressionDetails(1024, 95, 40, 60, original.size)
        fieldsOf(compressed, FileVariant.STORED) shouldContain "exif-ifd3-GPSLatitude"
        previewSize(compressed, FileVariant.SMALL) shouldBe (40 to 60)
        bytesOf(original, FileVariant.STORED) shouldBe fixtureBytes("rotated-with-place.jpg")
        files.findByFingerprint(original.sha256) shouldBe setOf(original.id, compressed.id)
    }

    @Test
    @Tag("CORE-COMP-3")
    fun `compressing the same original twice with the same settings stores the result once`() {
        val original = save("large.jpg", SaveMode.ORIGINAL)
        val first = files.compress(original.id, SETTINGS).shouldBeInstanceOf<CompressionOutcome.Compressed>()
        val second = files.compress(original.id, SETTINGS).shouldBeInstanceOf<CompressionOutcome.Compressed>()

        second.image.id shouldBe first.image.id
    }

    @Test
    @Tag("CORE-COMP-3")
    fun `a stored file that would not get smaller, or is animated, is not compressed`() {
        files.compress(save("tiny.png", SaveMode.ORIGINAL).id, SETTINGS) shouldBe CompressionOutcome.NotSmaller
        files.compress(save("animated.gif", SaveMode.ORIGINAL).id, SETTINGS) shouldBe CompressionOutcome.Animated
        files.compress(save("animated.png", SaveMode.ORIGINAL).id, SETTINGS) shouldBe CompressionOutcome.Animated
    }

    @Test
    @Tag("CORE-COMP-1")
    fun `tells which stored files are compressed`() {
        val original = save("large.jpg", SaveMode.ORIGINAL)
        val compressed = save("large.jpg", SaveMode.COMPRESSED)

        files.compressed(listOf(original.id, compressed.id)) shouldBe setOf(compressed.id)
        files.compressed(emptyList()) shouldBe emptySet()
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `the original of a large photo stays exactly as it was`() {
        val stored = save("large.jpg", SaveMode.ORIGINAL)

        stored.format shouldBe ImageFormat.JPEG
        (stored.width to stored.height) shouldBe (3000 to 2000)
        bytesOf(stored, FileVariant.STORED) shouldBe fixtureBytes("large.jpg")
    }

    @Test
    @Tag("CORE-IMG-3")
    @Tag("CORE-IMG-8")
    fun `a turned photo is compressed the right way up and keeps its date and place`() {
        val stored = save("rotated-with-place.jpg", SaveMode.COMPRESSED)

        stored.format shouldBe ImageFormat.WEBP
        (stored.width to stored.height) shouldBe (40 to 60)
        val fields = fieldsOf(stored, FileVariant.STORED)
        fields shouldContain "exif-ifd3-GPSLatitude"
        fields.any { "DateTimeOriginal" in it } shouldBe true
        orientationOf(stored, FileVariant.STORED) shouldBe 1
        previewSize(stored, FileVariant.SMALL) shouldBe (40 to 60)
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `the original keeps its metadata too`() {
        val stored = save("rotated-with-place.jpg", SaveMode.ORIGINAL)

        fieldsOf(stored, FileVariant.STORED) shouldContain "exif-ifd3-GPSLatitude"
    }

    @Test
    @Tag("CORE-IMG-8")
    fun `previews carry no camera details or places`() {
        val stored = save("rotated-with-place.jpg", SaveMode.ORIGINAL)

        fieldsOf(stored, FileVariant.SMALL).none { it.startsWith("exif-") } shouldBe true
        fieldsOf(stored, FileVariant.MEDIUM).none { it.startsWith("exif-") } shouldBe true
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `keeps the original when the compressed file would be larger`() {
        val stored = save("tiny.png", SaveMode.COMPRESSED)

        stored.format shouldBe ImageFormat.PNG
        bytesOf(stored, FileVariant.STORED) shouldBe fixtureBytes("tiny.png")
    }

    @ParameterizedTest
    @CsvSource("animated.gif, GIF, true", "animated.webp, WEBP, true", "animated.png, PNG, false")
    @Tag("CORE-IMG-3")
    @Tag("CORE-IMG-9")
    fun `never compresses animated images, and gives them an animated preview where libvips reads the animation`(
        fixture: String,
        format: ImageFormat,
        animatedPreview: Boolean,
    ) {
        val stored = save(fixture, SaveMode.COMPRESSED)

        stored.format shouldBe format
        stored.animated shouldBe true
        bytesOf(stored, FileVariant.STORED) shouldBe fixtureBytes(fixture)
        if (animatedPreview) {
            framesOf(stored, FileVariant.ANIMATED) shouldBe 3
            framesOf(stored, FileVariant.SMALL) shouldBe 1
        } else {
            files.open(stored.id, FileVariant.ANIMATED).shouldBeNull()
        }
    }

    @Test
    @Tag("CORE-IMG-7")
    fun `stores the same content once and finds it by both fingerprints`() {
        val first = save("rotated-with-place.jpg", SaveMode.COMPRESSED)
        val second = save("rotated-with-place.jpg", SaveMode.COMPRESSED)
        val original = save("rotated-with-place.jpg", SaveMode.ORIGINAL)

        second.id shouldBe first.id
        original.id shouldNotBe first.id
        files.findByFingerprint(original.sha256) shouldBe setOf(first.id, original.id)
        files.findByFingerprint(first.sha256) shouldBe setOf(first.id)
    }

    @ParameterizedTest
    @CsvSource(
        "drawing.svg,     UNSUPPORTED",
        "notes.txt,       UNSUPPORTED",
        "photo.heic,      HEIC",
        "huge-header.png, TOO_MANY_PIXELS",
    )
    @Tag("CORE-IMG-4")
    @Tag("CORE-IMG-5")
    fun `refuses files with a reason when they arrive`(
        fixture: String,
        reason: ImageRejection,
    ) {
        shouldThrow<ImageRejectedException> { uploads.receive(Files.newInputStream(fixture(fixture))) }.reason shouldBe
            reason
    }

    @Test
    @Tag("CORE-IMG-4")
    fun `tells clients the limits of the settings`() {
        uploads.limits() shouldBe UploadLimits(1024 * 1024, 100_000_000)
    }

    @Test
    @Tag("CORE-IMG-4")
    fun `refuses a file above the size limit of the settings`() {
        val big = fixtureBytes("small.png") + ByteArray(1024 * 1024)

        shouldThrow<ImageRejectedException> { uploads.receive(big.inputStream()) }.reason shouldBe
            ImageRejection.TOO_LARGE
    }

    @Test
    @Tag("CORE-IMG-5")
    fun `refuses a file that looks like an image but cannot be read`() {
        val received = uploads.receive(Files.newInputStream(fixture("broken.jpg")))

        shouldThrow<ImageRejectedException> { uploads.store(received, SaveMode.ORIGINAL, SETTINGS) }.reason shouldBe
            ImageRejection.UNREADABLE
    }

    @ParameterizedTest
    @CsvSource("JPEG", "PNG")
    @Tag("CORE-ITEM-6")
    fun `converts a stored image for downloading`(format: ConversionFormat) {
        val stored = save("animated.gif", SaveMode.ORIGINAL)
        val output = ByteArrayOutputStream()

        files.convert(stored.id, format, output)

        sniff(output.toByteArray()) shouldBe SniffedFormat.Supported(ImageFormat.valueOf(format.name))
    }

    private fun save(
        fixture: String,
        mode: SaveMode,
        settings: CompressionSettings = SETTINGS,
    ): StoredImage = uploads.store(uploads.receive(Files.newInputStream(fixture(fixture))), mode, settings)

    private fun bytesOf(
        stored: StoredImage,
        variant: FileVariant,
    ): ByteArray =
        files
            .open(stored.id, variant)
            .shouldNotBeNull()
            .open()
            .use { it.readAllBytes() }

    private fun previewSize(
        stored: StoredImage,
        variant: FileVariant,
    ): Pair<Int, Int> = read(stored, variant) { it.width to it.height }

    private fun fieldsOf(
        stored: StoredImage,
        variant: FileVariant,
    ): List<String> = read(stored, variant) { it.fields }

    private fun orientationOf(
        stored: StoredImage,
        variant: FileVariant,
    ): Int = read(stored, variant) { it.getInt("orientation") ?: 1 }

    private fun framesOf(
        stored: StoredImage,
        variant: FileVariant,
    ): Int = read(stored, variant, "[n=-1]") { it.getInt("n-pages") ?: 1 }

    private fun <T> read(
        stored: StoredImage,
        variant: FileVariant,
        options: String = "",
        what: (VImage) -> T,
    ): T {
        val copy = Files.createTempFile("magnest-check", ".img")
        try {
            Files.write(copy, bytesOf(stored, variant))
            val result = mutableListOf<T>()
            Vips.run { arena -> result += what(VImage.newFromFile(arena, "$copy$options")) }
            return result.single()
        } finally {
            Files.delete(copy)
        }
    }

    private fun sniff(bytes: ByteArray) = ImageSniffer.sniff(bytes.copyOf(ImageSniffer.HEADER_SIZE))

    private fun fixture(name: String): Path = Path.of(javaClass.getResource("/images/$name")!!.toURI())

    private fun fixtureBytes(name: String): ByteArray = Files.readAllBytes(fixture(name))
}
