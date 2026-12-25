import app.tidyfox.buildlogic.DownloadModelTask

// Search and groups: turns text into vectors with an on-device model, finds
// files by word, by meaning and by name, and groups the ones that belong
// together. Reads the database only, never files.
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
    implementation(libs.onnxruntime.android)

    testImplementation(libs.robolectric)
}

// multilingual-E5-small by Microsoft, MIT licence, int8.
val downloadModel = tasks.register<DownloadModelTask>("downloadModel") {
    description = "Fetches the embedding model and its vocabulary, checked by SHA-256."
    baseUrl = "https://huggingface.co/intfloat/multilingual-e5-small/resolve/614241f622f53c4eeff9890bdc4f31cfecc418b3"
    files = mapOf(
        "e5-small.onnx" to "onnx/model_qint8_avx512_vnni.onnx|dd476dd0c2514e9b9be83aeb3853fac0763e0bdf4a71645407587d77c48a2d88",
        "e5-small.spm" to "onnx/sentencepiece.bpe.model|cfc8146abe2a0488e9e2a0c56de7952f7c11ab059eca145a0a727afce0db2865",
    )
    trimmed = listOf("e5-small.onnx", "e5-small.spm")
    // Letters of Europe and India, and what all scripts share: digits, signs and accents.
    scripts = setOf(
        "COMMON", "INHERITED", "LATIN", "GREEK",
        "DEVANAGARI", "BENGALI", "GURMUKHI", "GUJARATI", "ORIYA", "TAMIL", "TELUGU", "KANNADA", "MALAYALAM",
    )
    downloadCache = File(gradle.gradleUserHomeDir, "caches/tidyfox-models")
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(downloadModel, DownloadModelTask::outputDir)
    }
}
