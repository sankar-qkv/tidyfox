package app.tidyfox.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/** Bytecode level for every module. Android and plain JVM modules share it. */
internal val JAVA_VERSION = JavaVersion.VERSION_17
private val JVM_TARGET = JvmTarget.JVM_17

/** Shared Android settings for both the app and library modules. */
internal fun Project.configureAndroidCommon(android: CommonExtension) {
    android.compileSdk = libs.versionInt("compileSdk")
    android.compileSdkMinor = libs.versionInt("compileSdkMinor")
    android.buildToolsVersion = libs.findVersion("buildTools").get().requiredVersion
    android.defaultConfig.minSdk = libs.versionInt("minSdk")
    android.defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    android.compileOptions.sourceCompatibility = JAVA_VERSION
    android.compileOptions.targetCompatibility = JAVA_VERSION

    // Robolectric tests read Android resources.
    android.testOptions.unitTests.isIncludeAndroidResources = true
    // Robolectric loads native SQLite; newer JDKs warn unless this is allowed.
    tasks.withType<Test>().configureEach {
        jvmArgs("--enable-native-access=ALL-UNNAMED")
    }

    configureKotlinCompile(pinJdkRelease = false)
}

/** Shared settings for plain Kotlin/JVM modules (no Android dependency). */
internal fun Project.configureJvmCommon() {
    extensions.configure<JavaPluginExtension> {
        sourceCompatibility = JAVA_VERSION
        targetCompatibility = JAVA_VERSION
    }
    tasks.withType<JavaCompile>().configureEach {
        options.release.set(JAVA_VERSION.majorVersion.toInt())
    }
    configureKotlinCompile(pinJdkRelease = true)
}

/**
 * @param pinJdkRelease compile against the JDK 17 API even when a newer JDK runs
 *   the build. Only for JVM modules; Android modules compile against android.jar.
 */
private fun Project.configureKotlinCompile(pinJdkRelease: Boolean) {
    // CI passes -Ptidyfox.warningsAsErrors=true so warnings cannot pile up.
    val warningsAsErrors = providers.gradleProperty("tidyfox.warningsAsErrors")
        .map(String::toBoolean)
        .orElse(false)

    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JVM_TARGET)
            allWarningsAsErrors.set(warningsAsErrors)
            if (pinJdkRelease) {
                freeCompilerArgs.add("-Xjdk-release=${JAVA_VERSION.majorVersion}")
            }
        }
    }
}
