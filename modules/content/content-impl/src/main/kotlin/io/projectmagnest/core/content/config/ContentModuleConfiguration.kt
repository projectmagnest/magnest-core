package io.projectmagnest.core.content.config

import io.projectmagnest.core.content.adapter.inbound.facade.ContentFileUsage
import io.projectmagnest.core.content.adapter.inbound.facade.ContentStorageUsage
import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.ContentCleanupRepository
import io.projectmagnest.core.content.application.port.ItemListings
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.StorageUsageReader
import io.projectmagnest.core.content.application.usecase.CollectionsUseCase
import io.projectmagnest.core.content.application.usecase.FileUsageUseCase
import io.projectmagnest.core.content.application.usecase.ItemFilesUseCase
import io.projectmagnest.core.content.application.usecase.ItemsUseCase
import io.projectmagnest.core.content.application.usecase.LibraryUseCase
import io.projectmagnest.core.content.application.usecase.PurgeContentUseCase
import io.projectmagnest.core.content.application.usecase.RoomForImagesUseCase
import io.projectmagnest.core.content.application.usecase.UploadImageUseCase
import io.projectmagnest.core.storage.api.DiskSpace
import io.projectmagnest.core.storage.api.FileUsage
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.users.api.StorageUsage
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires the content context: images, the library, collections, the item view and the trash. */
@Configuration(proxyBeanMethods = false)
class ContentModuleConfiguration {
    @Bean
    fun uploadImageUseCase(
        uploads: ImageUploads,
        files: StoredFiles,
        items: ItemRepository,
        collections: CollectionRepository,
        clock: Clock,
    ) = UploadImageUseCase(uploads, files, items, collections, clock)

    @Bean
    fun roomForImagesUseCase(disk: DiskSpace) = RoomForImagesUseCase(disk)

    @Bean
    fun libraryUseCase(listings: ItemListings) = LibraryUseCase(listings)

    @Bean
    fun collectionsUseCase(
        collections: CollectionRepository,
        listings: ItemListings,
        clock: Clock,
    ) = CollectionsUseCase(collections, listings, clock)

    @Bean
    fun itemsUseCase(
        items: ItemRepository,
        listings: ItemListings,
        collections: CollectionRepository,
        clock: Clock,
    ) = ItemsUseCase(items, listings, collections, clock)

    @Bean
    fun itemFilesUseCase(
        items: ItemRepository,
        files: StoredFiles,
    ) = ItemFilesUseCase(items, files)

    @Bean
    fun purgeContentUseCase(
        cleanup: ContentCleanupRepository,
        clock: Clock,
    ) = PurgeContentUseCase(cleanup, clock)

    @Bean
    fun fileUsageUseCase(
        items: ItemRepository,
        usage: StorageUsageReader,
    ) = FileUsageUseCase(items, usage)

    /** Storage's clean-up asks this before it removes a file. */
    @Bean
    fun contentFileUsage(usage: FileUsageUseCase): FileUsage = ContentFileUsage(usage)

    /** Storage per user in Admin › Users (CORE-IMG-13); users asks for it through users-api. */
    @Bean
    fun contentStorageUsage(usage: FileUsageUseCase): StorageUsage = ContentStorageUsage(usage)
}
