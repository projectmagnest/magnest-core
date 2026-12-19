package io.projectmagnest.core.storage.config

import io.projectmagnest.core.storage.adapter.outbound.file.MediaFolder
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** Wires the storage context. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StorageProperties::class)
class StorageModuleConfiguration {
    /** A media folder that cannot be written stops the start, with an explanation (CORE-START-1). */
    @Bean
    fun mediaFolder(properties: StorageProperties): MediaFolder = MediaFolder(properties.mediaDir).prepare()
}
