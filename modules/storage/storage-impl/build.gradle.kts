plugins {
    id("magnest.module-impl")
}

dependencies {
    // libvips through Java FFM: reads JPEG, PNG, GIF, WebP and AVIF, writes WebP previews and compressed images
    // (CORE-IMG-3, 4, 8). Needs the native libvips (Docker image: apk add vips; developers: brew install vips).
    implementation(libs.vips.ffm.core)
}

// Component tests read the processed images back with libvips to check sizes, frames and metadata.
dependencies {
    "componentTestImplementation"(libs.vips.ffm.core)
}
