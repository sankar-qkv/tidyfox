import java.util.Properties

// The installable app: Compose UI, navigation and the Hilt graph.
plugins {
    alias(libs.plugins.tidyfox.android.application)
    alias(libs.plugins.tidyfox.android.compose)
    alias(libs.plugins.tidyfox.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.tidyfox"

    defaultConfig {
        applicationId = "app.tidyfox"
        versionCode = 1
        versionName = "1.0.0"
    }

    // The search engine is native code. Every phone with Android 11 or later runs one of these.
    val phoneTypes = buildList {
        add("arm64-v8a")
        add("armeabi-v7a")
        if (providers.gradleProperty("tidyfox.emulator").orNull.toBoolean()) add("x86_64")
    }
    if (providers.gradleProperty("tidyfox.splitApks").orNull.toBoolean()) {
        // One smaller APK per phone type, for downloads outside an app store.
        splits.abi {
            isEnable = true
            reset()
            include(*phoneTypes.toTypedArray())
        }
    } else {
        defaultConfig.ndk.abiFilters += phoneTypes
    }

    // Compressed native code: a much smaller download, unpacked once when installed.
    packaging.jniLibs.useLegacyPackaging = true

    // Tables for ciphers that no PDF uses.
    packaging.resources.excludes += "org/bouncycastle/pqc/**"

    // BuildConfig.DEBUG shows the text-index debug screen in debug builds only.
    buildFeatures {
        buildConfig = true
    }

    // Stored uncompressed, so the search model is mapped from the APK instead of copied out of it.
    androidResources {
        noCompress += "onnx"
    }

    // The key stays on the machine that makes releases; without it, release APKs are unsigned.
    val keyFile = rootProject.file("keystore.properties")
    if (keyFile.exists()) {
        val key = Properties().apply { keyFile.inputStream().use(::load) }
        signingConfigs.create("release") {
            storeFile = rootProject.file(key.getProperty("storeFile"))
            storePassword = key.getProperty("storePassword")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("keyPassword") ?: storePassword
        }
    }

    buildTypes {
        debug {
            // Lets a debug build sit next to a release build on the same phone.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.db)
    implementation(projects.scanner)
    implementation(projects.extract)
    implementation(projects.index)
    // v1.1 photo module, kept compiling and tested but not wired into the v1.0 screens.
    implementation(projects.photos)
    implementation(projects.analyzers)
    implementation(projects.actions)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    // Type-safe destinations are @Serializable classes.
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    // Thumbnails from content:// URIs. coil-compose pulls in no network module.
    implementation(libs.coil.compose)

    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
