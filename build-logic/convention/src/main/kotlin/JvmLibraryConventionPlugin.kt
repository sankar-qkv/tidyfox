import app.tidyfox.buildlogic.addUnitTestDependencies
import app.tidyfox.buildlogic.configureJvmCommon
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * For pure Kotlin modules with no Android dependency (for example :core:model
 * and :analyzers). Their tests run on the JVM in seconds, without a phone.
 */
class JvmLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.jvm")
            configureJvmCommon()
            addUnitTestDependencies()
        }
    }
}
