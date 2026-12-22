package io.projectmagnest.core.storage.adapter.inbound.facade

import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.ReceivedImage
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredImage
import io.projectmagnest.core.storage.api.UploadLimits
import io.projectmagnest.core.storage.application.usecase.DiscardImageUseCase
import io.projectmagnest.core.storage.application.usecase.ReceiveImageUseCase
import io.projectmagnest.core.storage.application.usecase.StoreImageUseCase
import io.projectmagnest.core.storage.domain.ImageLimits
import java.io.InputStream

/** [ImageUploads] for other contexts (content saves uploads through it). */
class ImageUploadsAdapter(
    private val receive: ReceiveImageUseCase,
    private val store: StoreImageUseCase,
    private val discard: DiscardImageUseCase,
    private val limits: () -> ImageLimits,
) : ImageUploads {
    override fun limits(): UploadLimits = limits.invoke().let { UploadLimits(it.maxFileSize, it.maxPixels) }

    override fun receive(input: InputStream): ReceivedImage = receive.execute(input)

    override fun store(
        image: ReceivedImage,
        mode: SaveMode,
        settings: CompressionSettings,
    ): StoredImage = store.execute(image, mode, settings)

    override fun discard(image: ReceivedImage) = discard.execute(image)
}
