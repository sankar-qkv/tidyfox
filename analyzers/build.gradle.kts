// One class per analyzer, all behind the same interface. Pure Kotlin on purpose:
// analyzers only read and suggest, so they cannot reach Android storage, and
// their tests run on the JVM in seconds. Do not add a dependency on :actions.
plugins {
    alias(libs.plugins.tidyfox.jvm.library)
    alias(libs.plugins.tidyfox.hilt)
}

dependencies {
    implementation(projects.core.model)
    implementation(libs.kotlinx.coroutines.core)
}
