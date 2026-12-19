// Shared Spring web infrastructure used by every -impl module: error responses as problem details.
// Registered as a Spring Boot auto-configuration, so it is active in component tests too.
import io.projectmagnest.build.libs

plugins {
    id("magnest.spring-library")
}

dependencies {
    api(project(":platform:common"))
    implementation(libs.spring.boot.starter.webmvc)
    testImplementation(libs.spring.boot.starter.test)
}
