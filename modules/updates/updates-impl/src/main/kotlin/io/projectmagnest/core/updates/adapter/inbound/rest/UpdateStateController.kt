package io.projectmagnest.core.updates.adapter.inbound.rest

import io.projectmagnest.core.openapi.updates.api.UpdateStateApi
import io.projectmagnest.core.openapi.updates.model.UpdateState
import io.projectmagnest.core.updates.application.usecase.GetUpdateStateUseCase
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController

/** "Magnest is being updated" for everyone signed in (CORE-UPD-5). */
@RestController
class UpdateStateController(
    private val state: GetUpdateStateUseCase,
) : UpdateStateApi {
    override fun getUpdateState(): ResponseEntity<UpdateState> =
        ResponseEntity.ok(UpdateState(updating = state.updating()))
}
