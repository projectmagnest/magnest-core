package io.projectmagnest.core.content.config

import io.projectmagnest.core.content.application.port.CompressionRepository
import io.projectmagnest.core.content.application.port.CompressionRunLauncher
import io.projectmagnest.core.content.application.port.CompressionRunRepository
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.SaveSettingsSource
import io.projectmagnest.core.content.application.usecase.BackfillStorageDetailsUseCase
import io.projectmagnest.core.content.application.usecase.CompressImageUseCase
import io.projectmagnest.core.content.application.usecase.CompressionChoicesUseCase
import io.projectmagnest.core.content.application.usecase.CompressionRunsUseCase
import io.projectmagnest.core.content.application.usecase.RoomForImagesUseCase
import io.projectmagnest.core.content.application.usecase.RunCompressionUseCase
import io.projectmagnest.core.content.application.usecase.SaveOptionsUseCase
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.StoredFiles
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires compressing saved images and the save options (CORE-IMG-3, 14, 16; CORE-COMP-1 to 5). */
@Configuration(proxyBeanMethods = false)
class ContentCompressionConfiguration {
    @Bean
    fun compressImageUseCase(
        items: ItemRepository,
        compression: CompressionRepository,
        files: StoredFiles,
        settings: SaveSettingsSource,
    ) = CompressImageUseCase(items, compression, files, settings)

    @Bean
    fun compressionChoicesUseCase(
        compression: CompressionRepository,
        files: StoredFiles,
        settings: SaveSettingsSource,
    ) = CompressionChoicesUseCase(compression, files, settings)

    @Bean
    fun compressionRunsUseCase(
        runs: CompressionRunRepository,
        compression: CompressionRepository,
        launcher: CompressionRunLauncher,
        clock: Clock,
    ) = CompressionRunsUseCase(runs, compression, launcher, clock)

    @Bean
    fun runCompressionUseCase(
        runs: CompressionRunRepository,
        compress: CompressImageUseCase,
        clock: Clock,
    ) = RunCompressionUseCase(runs, compress, clock)

    @Bean
    fun backfillStorageDetailsUseCase(
        compression: CompressionRepository,
        files: StoredFiles,
    ) = BackfillStorageDetailsUseCase(compression, files)

    @Bean
    fun saveOptionsUseCase(
        uploads: ImageUploads,
        settings: SaveSettingsSource,
        room: RoomForImagesUseCase,
    ) = SaveOptionsUseCase(uploads, settings, room)
}
