// Public contract of a bounded context (<context>-api): facade interfaces, DTOs, events, ids.
// Depends only on :platform:common. No Spring Web, no jOOQ. See docs/architecture-overview.md.
import io.projectmagnest.build.libs

plugins {
    id("magnest.kotlin-conventions")
    `java-library`
}

dependencies {
    api(project(":platform:common"))
    testImplementation(project(":platform:architecture-rules"))
}

configurations.configureEach {
    dependencies.configureEach {
        if (this is ProjectDependency && path != ":platform:common" && path != ":platform:architecture-rules" &&
            !path.endsWith("-api")
        ) {
            throw GradleException("${project.path}: an -api module may depend only on :platform:common and other -api modules, not on $path")
        }
    }
}
