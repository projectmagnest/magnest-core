package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.ReceivedImage
import io.projectmagnest.core.storage.application.port.UploadArea

/** Throws a received image away, e.g. a duplicate the user still has to decide on (CORE-IMG-7: not kept). */
class DiscardImageUseCase(
    private val uploads: UploadArea,
) {
    fun execute(image: ReceivedImage) = uploads.deleteUpload(image.token)
}
