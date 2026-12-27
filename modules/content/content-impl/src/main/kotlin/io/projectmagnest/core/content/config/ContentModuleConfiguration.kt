package io.projectmagnest.core.content.config

import io.projectmagnest.core.content.adapter.inbound.facade.ContentFileUsage
import io.projectmagnest.core.content.adapter.inbound.facade.ContentStorageUsage
import io.projectmagnest.core.content.application.port.CollectionNameList
import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.DeletedSectionRepository
import io.projectmagnest.core.content.application.port.ItemListings
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.SaveSettingsSource
import io.projectmagnest.core.content.application.port.SectionRepository
import io.projectmagnest.core.content.application.port.StorageUsageReader
import io.projectmagnest.core.content.application.port.UploadRequestRepository
import io.projectmagnest.core.content.application.usecase.CollectionsUseCase
import io.projectmagnest.core.content.application.usecase.FileUsageUseCase
import io.projectmagnest.core.content.application.usecase.ItemFilesUseCase
import io.projectmagnest.core.content.application.usecase.ItemsUseCase
import io.projectmagnest.core.content.application.usecase.LibraryUseCase
import io.projectmagnest.core.content.application.usecase.ListCollectionNamesUseCase
import io.projectmagnest.core.content.application.usecase.RoomForImagesUseCase
import io.projectmagnest.core.content.application.usecase.SectionsUseCase
import io.projectmagnest.core.content.application.usecase.UploadImageUseCase
import io.projectmagnest.core.content.domain.TrashPeriod
import io.projectmagnest.core.storage.api.DiskSpace
import io.projectmagnest.core.storage.api.FileUsage
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.users.api.StorageUsage
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires the content context: images, the library, collections and their sections, the item view and the trash. */
@Configuration(proxyBeanMethods = false)
class ContentModuleConfiguration {
    @Bean
    fun uploadImageUseCase(
        uploads: ImageUploads,
        files: StoredFiles,
        items: ItemRepository,
        collections: CollectionRepository,
        sections: SectionRepository,
        requests: UploadRequestRepository,
        settings: SaveSettingsSource,
        clock: Clock,
    ) = UploadImageUseCase(uploads, files, items, collections, sections, requests, settings, clock)

    @Bean
    fun listCollectionNamesUseCase(names: CollectionNameList) = ListCollectionNamesUseCase(names)

    @Bean
    fun roomForImagesUseCase(disk: DiskSpace) = RoomForImagesUseCase(disk)

    @Bean
    fun libraryUseCase(listings: ItemListings) = LibraryUseCase(listings)

    @Bean
    fun collectionsUseCase(
        collections: CollectionRepository,
        listings: ItemListings,
        period: TrashPeriod,
        clock: Clock,
    ) = CollectionsUseCase(collections, listings, period, clock)

    @Bean
    fun itemsUseCase(
        items: ItemRepository,
        listings: ItemListings,
        collections: CollectionRepository,
        sections: SectionRepository,
        period: TrashPeriod,
        clock: Clock,
    ) = ItemsUseCase(items, listings, collections, sections, period, clock)

    @Bean
    fun sectionsUseCase(
        collections: CollectionRepository,
        sections: SectionRepository,
        deletedSections: DeletedSectionRepository,
        listings: ItemListings,
        clock: Clock,
    ) = SectionsUseCase(collections, sections, deletedSections, listings, clock)

    @Bean
    fun itemFilesUseCase(
        items: ItemRepository,
        files: StoredFiles,
    ) = ItemFilesUseCase(items, files)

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
