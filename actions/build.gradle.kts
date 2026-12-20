// The ONLY module allowed to trash, rename or move a file.
// Plan -> preview -> MediaStore request -> journal, with undo for every batch.
plugins {
    alias(libs.plugins.tidyfox.android.library)
    alias(libs.plugins.tidyfox.hilt)
}

dependencies {
    // Plans and journal rows are built from model types, so callers need them.
    api(projects.core.model)
    api(libs.kotlinx.coroutines.core)
    implementation(projects.core.common)
    implementation(projects.core.db)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.robolectric)
}
