package io.projectmagnest.core.content.config

import io.projectmagnest.core.content.application.port.ContentCleanupRepository
import io.projectmagnest.core.content.application.port.DeletedSectionRepository
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.TrashRepository
import io.projectmagnest.core.content.application.port.UploadRequestRepository
import io.projectmagnest.core.content.application.usecase.PurgeContentUseCase
import io.projectmagnest.core.content.application.usecase.TrashUseCase
import io.projectmagnest.core.content.domain.TrashPeriod
import io.projectmagnest.core.storage.api.FileRelease
import io.projectmagnest.core.storage.api.StoredFiles
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires the trash (CORE-TRASH): its setting, the trash page, deleting forever and the automatic removal. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TrashProperties::class)
class ContentTrashConfiguration {
    /** How long this server keeps things in the trash (CORE-TRASH-6, `MAGNEST_TRASH_DAYS`). */
    @Bean
    fun trashPeriod(properties: TrashProperties): TrashPeriod = properties.period

    @Bean
    fun purgeContentUseCase(
        cleanup: ContentCleanupRepository,
        release: FileRelease,
        uploadRequests: UploadRequestRepository,
        deletedSections: DeletedSectionRepository,
        clock: Clock,
    ) = PurgeContentUseCase(cleanup, release, uploadRequests, deletedSections, clock)

    @Bean
    fun trashUseCase(
        trash: TrashRepository,
        items: ItemRepository,
        files: StoredFiles,
        release: FileRelease,
        period: TrashPeriod,
    ) = TrashUseCase(trash, items, files, release, period)
}
