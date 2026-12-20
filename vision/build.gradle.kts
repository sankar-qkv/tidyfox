// Image math: pHash and dHash, Laplacian blur score, exposure, best-shot scorer.
// OpenCV and ML Kit are added in the phases that need them.
plugins {
    alias(libs.plugins.tidyfox.android.library)
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)

    testImplementation(libs.robolectric)
}
