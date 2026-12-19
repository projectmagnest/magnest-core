// Tiny shared kernel. Pure Kotlin: no Spring, no jOOQ. Every module may depend on it.
// Keep it small: only what is truly shared by all contexts. See platform/common/docs/index.md.
plugins {
    id("magnest.kotlin-conventions")
    `java-library`
}
