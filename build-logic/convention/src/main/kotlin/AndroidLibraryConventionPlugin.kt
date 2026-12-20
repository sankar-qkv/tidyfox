import app.tidyfox.buildlogic.addUnitTestDependencies
import app.tidyfox.buildlogic.configureAndroidCommon
import app.tidyfox.buildlogic.libs
import app.tidyfox.buildlogic.versionInt
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** For Android library modules such as :core:db, :scanner and :actions. */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.library")

            extensions.configure<LibraryExtension> {
                configureAndroidCommon(this)
                // ":core:db" -> "app.tidyfox.core.db", so namespaces always match module paths.
                namespace = "app.tidyfox." + path.removePrefix(":").replace(':', '.')
                // Instrumented tests in libraries run against the same SDK as the app.
                testOptions.targetSdk = libs.versionInt("targetSdk")
            }

            addUnitTestDependencies()
        }
    }
}
