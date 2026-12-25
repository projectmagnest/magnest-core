package io.projectmagnest.core.backup.adapter.outbound.buildinfo

import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.info.BuildProperties

/** This server's version from META-INF/build-info.properties, `dev` for a local build. */
object BuildInfoVersion {
    fun of(buildProperties: ObjectProvider<BuildProperties>): String = buildProperties.ifAvailable?.version ?: "dev"
}
