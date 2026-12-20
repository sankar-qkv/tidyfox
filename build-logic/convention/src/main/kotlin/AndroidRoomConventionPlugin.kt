import androidx.room.gradle.RoomExtension
import com.android.build.api.dsl.CommonExtension
import app.tidyfox.buildlogic.libs
import app.tidyfox.buildlogic.library
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/** Adds Room with KSP. Schemas are exported to `schemas/` and committed, so migrations can be tested. */
class AndroidRoomConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("androidx.room")
            pluginManager.apply("com.google.devtools.ksp")

            extensions.configure<RoomExtension> {
                schemaDirectory("$projectDir/schemas")
            }
            // MigrationTestHelper reads old schemas as assets; JVM tests need them too.
            extensions.configure<CommonExtension> {
                sourceSets.getByName("test").assets.directories.add("$projectDir/schemas")
            }

            dependencies {
                add("implementation", libs.library("room-runtime"))
                add("implementation", libs.library("room-ktx"))
                add("ksp", libs.library("room-compiler"))
                add("testImplementation", libs.library("room-testing"))
            }
        }
    }
}
