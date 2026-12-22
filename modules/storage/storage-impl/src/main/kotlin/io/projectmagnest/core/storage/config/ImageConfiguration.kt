package io.projectmagnest.core.storage.config

import io.projectmagnest.core.storage.adapter.inbound.facade.ImageUploadsAdapter
import io.projectmagnest.core.storage.adapter.outbound.image.ThreadPoolProcessingSlots
import io.projectmagnest.core.storage.adapter.outbound.image.VipsImageProcessor
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.application.port.MediaStore
import io.projectmagnest.core.storage.application.port.ProcessingSlots
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import io.projectmagnest.core.storage.application.port.UploadArea
import io.projectmagnest.core.storage.application.usecase.CompressStoredImageUseCase
import io.projectmagnest.core.storage.application.usecase.DiscardImageUseCase
import io.projectmagnest.core.storage.application.usecase.DiskSpaceUseCase
import io.projectmagnest.core.storage.application.usecase.ReceiveImageUseCase
import io.projectmagnest.core.storage.application.usecase.StoreImageUseCase
import io.projectmagnest.core.storage.domain.ImageLimits
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires saving images: libvips, the processing threads and the upload use cases (CORE-IMG-3, 4, 5, 8, 9). */
@Configuration(proxyBeanMethods = false)
class ImageConfiguration {
    /** Without libvips the server does not start ([LibvipsFailureAnalyzer] explains what to install). */
    @Bean
    fun imageProcessor(): ImageProcessor = VipsImageProcessor()

    @Bean(destroyMethod = "close")
    fun processingSlots(properties: ImageProperties) = ThreadPoolProcessingSlots(properties.processingThreads)

    @Bean
    fun receiveImageUseCase(
        uploads: UploadArea,
        processor: ImageProcessor,
        slots: ProcessingSlots,
        properties: ImageProperties,
        diskSpace: DiskSpaceUseCase,
    ) = ReceiveImageUseCase(uploads, processor, slots, { limits(properties) }, diskSpace::requireRoom)

    @Bean
    fun storeImageUseCase(
        uploads: UploadArea,
        media: MediaStore,
        processor: ImageProcessor,
        slots: ProcessingSlots,
        files: StoredFileRepository,
        clock: Clock,
        diskSpace: DiskSpaceUseCase,
    ) = StoreImageUseCase(uploads, media, processor, slots, files, clock, diskSpace::requireRoom)

    /** Compressing images already saved (CORE-COMP-3, 4), on the same processing threads as saving. */
    @Bean
    fun compressStoredImageUseCase(
        uploads: UploadArea,
        media: MediaStore,
        processor: ImageProcessor,
        slots: ProcessingSlots,
        files: StoredFileRepository,
        clock: Clock,
        diskSpace: DiskSpaceUseCase,
    ) = CompressStoredImageUseCase(uploads, media, processor, slots, files, clock, diskSpace::requireRoom)

    @Bean
    fun discardImageUseCase(uploads: UploadArea) = DiscardImageUseCase(uploads)

    @Bean
    fun imageUploads(
        receive: ReceiveImageUseCase,
        store: StoreImageUseCase,
        discard: DiscardImageUseCase,
        properties: ImageProperties,
    ) = ImageUploadsAdapter(receive, store, discard, { limits(properties) })

    private fun limits(properties: ImageProperties) =
        ImageLimits(properties.maxFileSize.toBytes(), properties.maxPixels)
}
