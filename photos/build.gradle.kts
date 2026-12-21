// v1.1 photo module (Phase 10). Reads MediaStore photos and videos into the media
// table, with incremental sync. Read-only: it never changes a file. Kept out of
// the v1.0 document path; nothing in v1.0 schedules its scans.
plugins {
    alias(libs.plugins.tidyfox.android.library)
    alias(libs.plugins.tidyfox.hilt)
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.db)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)

    // Background scans
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.robolectric)
}
