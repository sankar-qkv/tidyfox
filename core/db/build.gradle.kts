// Room database: media, features, suggestion groups and the action journal.
plugins {
    alias(libs.plugins.tidyfox.android.library)
    alias(libs.plugins.tidyfox.android.room)
    alias(libs.plugins.tidyfox.hilt)
}

dependencies {
    api(projects.core.model)
    // MediaIndex returns Flow, so callers need coroutines on their classpath.
    api(libs.kotlinx.coroutines.core)
    implementation(projects.core.common)

    testImplementation(libs.robolectric)
}
