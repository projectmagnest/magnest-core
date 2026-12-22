package io.projectmagnest.core.storage

import org.springframework.boot.autoconfigure.SpringBootApplication

/** Spring context of the storage module alone, used by every @ComponentTest of this module. */
@SpringBootApplication
class StorageComponentTestApplication

/** The PRD's default settings for compressed images: 1024 px, 95 %. */
val SETTINGS =
    io.projectmagnest.core.storage.api
        .CompressionSettings(1024, 95)
