// The ONLY module allowed to trash, archive, rename or move a file.
// Plan -> safety rules -> journal -> file operation -> journal, with undo for every batch.
// Documents use real file operations; v1.1 photos use MediaStore trash requests (actions.photos).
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

    // The daily trash purge
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.robolectric)
}
