package io.projectmagnest.core.content.config

import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.CollectionVisibility
import io.projectmagnest.core.content.application.port.DeletedSectionRepository
import io.projectmagnest.core.content.application.port.ItemListings
import io.projectmagnest.core.content.application.port.SectionRepository
import io.projectmagnest.core.content.application.usecase.HidingUseCase
import io.projectmagnest.core.content.application.usecase.SectionsUseCase
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires sections inside collections (CORE-SEC) and hiding collections from the library (CORE-HID). */
@Configuration(proxyBeanMethods = false)
class ContentInsideCollectionsConfiguration {
    @Bean
    fun sectionsUseCase(
        collections: CollectionRepository,
        sections: SectionRepository,
        deletedSections: DeletedSectionRepository,
        listings: ItemListings,
        clock: Clock,
    ) = SectionsUseCase(collections, sections, deletedSections, listings, clock)

    @Bean
    fun hidingUseCase(
        collections: CollectionRepository,
        visibility: CollectionVisibility,
        clock: Clock,
    ) = HidingUseCase(collections, visibility, clock)
}
