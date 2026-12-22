package io.projectmagnest.core.storage.config

import io.projectmagnest.core.storage.adapter.inbound.facade.DiskSpaceAdapter
import io.projectmagnest.core.storage.adapter.inbound.facade.FileReleaseAdapter
import io.projectmagnest.core.storage.adapter.inbound.facade.StoredFilesAdapter
import io.projectmagnest.core.storage.adapter.outbound.file.FileMediaStore
import io.projectmagnest.core.storage.adapter.outbound.file.FileStoreDiskProbe
import io.projectmagnest.core.storage.adapter.outbound.file.FileUploadArea
import io.projectmagnest.core.storage.adapter.outbound.file.MediaFolder
import io.projectmagnest.core.storage.api.DiskSpace
import io.projectmagnest.core.storage.api.FileRelease
import io.projectmagnest.core.storage.api.FileUsage
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.application.port.MediaStore
import io.projectmagnest.core.storage.application.port.ProcessingSlots
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import io.projectmagnest.core.storage.application.port.UploadArea
import io.projectmagnest.core.storage.application.usecase.CleanUpStorageUseCase
import io.projectmagnest.core.storage.application.usecase.CompressStoredImageUseCase
import io.projectmagnest.core.storage.application.usecase.DiskSpaceUseCase
import io.projectmagnest.core.storage.application.usecase.StoredFilesUseCase
import io.projectmagnest.core.storage.domain.DiskThresholds
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.nio.file.Files
import java.time.Clock

/** Wires the storage context: folders, files and their cleanup. Image processing: [ImageConfiguration]. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StorageProperties::class, ImageProperties::class)
class StorageModuleConfiguration {
    /** A media folder that cannot be written stops the start, with an explanation (CORE-START-1). */
    @Bean
    fun mediaFolder(properties: StorageProperties): MediaFolder = MediaFolder(properties.mediaDir).prepare()

    @Bean
    fun mediaStore(folder: MediaFolder): MediaStore = FileMediaStore(folder)

    @Bean
    fun uploadArea(folder: MediaFolder): UploadArea = FileUploadArea(folder)

    /**
     * Free space of the media disk and, if [StorageProperties.databaseDir] is a folder the server can see, of the
     * database's disk (CORE-IMG-11, 12).
     */
    @Bean
    fun diskSpaceUseCase(
        properties: StorageProperties,
        folder: MediaFolder,
    ): DiskSpaceUseCase {
        val databaseDir = properties.databaseDir?.takeIf { Files.isDirectory(it) }
        if (databaseDir == null) {
            log.info("Watching free space on the media disk only; the database's disk is not mounted")
        }
        val thresholds =
            DiskThresholds(properties.lowSpace.toBytes(), properties.lowSpacePercent, properties.fullSpace.toBytes())
        return DiskSpaceUseCase(FileStoreDiskProbe(listOfNotNull(folder.path, databaseDir)), thresholds)
    }

    @Bean
    fun diskSpace(diskSpace: DiskSpaceUseCase): DiskSpace = DiskSpaceAdapter(diskSpace)

    @Bean
    fun storedFilesUseCase(
        media: MediaStore,
        files: StoredFileRepository,
        processor: ImageProcessor,
        slots: ProcessingSlots,
    ) = StoredFilesUseCase(media, files, processor, slots)

    @Bean
    fun storedFiles(
        files: StoredFilesUseCase,
        compress: CompressStoredImageUseCase,
        cleanUp: CleanUpStorageUseCase,
    ) = StoredFilesAdapter(files, compress, cleanUp)

    /**
     * [FileUsage] comes from the context that points to files (content). Without it nothing is ever considered
     * unused, so no stored file is removed by mistake.
     */
    @Bean
    fun cleanUpStorageUseCase(
        uploads: UploadArea,
        media: MediaStore,
        files: StoredFileRepository,
        usage: ObjectProvider<FileUsage>,
        clock: Clock,
    ) = CleanUpStorageUseCase(uploads, media, files, usage.getIfAvailable { FileUsage { ids -> ids.toSet() } }, clock)

    /** Content releases the files of items it deleted for good (CORE-TRASH-4, 5). */
    @Bean
    fun fileRelease(cleanUp: CleanUpStorageUseCase): FileRelease = FileReleaseAdapter(cleanUp)

    private companion object {
        val log: Logger = LoggerFactory.getLogger(StorageModuleConfiguration::class.java)
    }
}
