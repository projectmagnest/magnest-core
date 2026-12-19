package io.projectmagnest.core.setup.adapter.outbound.buildinfo

import io.projectmagnest.core.setup.application.port.ServerVersionProvider
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.info.BuildProperties
import org.springframework.stereotype.Component

/** Reads the version from META-INF/build-info.properties, written by the :app build. */
@Component
class BuildInfoServerVersionProvider(
    private val buildProperties: ObjectProvider<BuildProperties>,
) : ServerVersionProvider {
    override fun serverVersion(): String = buildProperties.ifAvailable?.version ?: DEVELOPMENT_VERSION

    private companion object {
        const val DEVELOPMENT_VERSION = "dev"
    }
}
