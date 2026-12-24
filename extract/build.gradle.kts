// Reads the text out of PDFs, slides, Word files and notes, and fills the
// doc and chunk tables. Read-only: it opens files for reading and never
// changes, moves or deletes one (SourceSafetyTest checks this).
plugins {
    alias(libs.plugins.tidyfox.android.library)
    alias(libs.plugins.tidyfox.hilt)
}

android {
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.db)
    implementation(projects.analyzers)
    implementation(projects.index)
    implementation(libs.androidx.core.ktx)
    implementation(libs.pdfbox.android)
    implementation(libs.mlkit.text.recognition)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.robolectric)
}
