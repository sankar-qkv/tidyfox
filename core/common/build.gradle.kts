// Shared utilities: coroutine dispatchers, Result types, size and date formatting.
plugins {
    alias(libs.plugins.tidyfox.android.library)
    alias(libs.plugins.tidyfox.hilt)
}

dependencies {
    api(projects.core.model)
    api(libs.kotlinx.coroutines.android)
}
