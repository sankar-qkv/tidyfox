import app.tidyfox.buildlogic.CheckForbiddenPermissionsTask
import app.tidyfox.buildlogic.addUnitTestDependencies
import app.tidyfox.buildlogic.configureAndroidCommon
import app.tidyfox.buildlogic.libs
import app.tidyfox.buildlogic.versionInt
import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register

/** For the single `:app` module: the installable APK. */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")

            extensions.configure<ApplicationExtension> {
                configureAndroidCommon(this)
                defaultConfig.targetSdk = libs.versionInt("targetSdk")
                lint {
                    // Lint findings in any module fail the app build.
                    checkDependencies = true
                    abortOnError = true
                }
            }

            registerForbiddenPermissionsCheck()
            addUnitTestDependencies()
        }
    }

    /**
     * For every variant, adds `check<Variant>ForbiddenPermissions` and makes both
     * `assemble<Variant>` and `check` depend on it, so no APK with network
     * access can ever be built.
     */
    private fun Project.registerForbiddenPermissionsCheck() {
        extensions.configure<ApplicationAndroidComponentsExtension> {
            onVariants { variant ->
                val variantName = variant.name.replaceFirstChar(Char::uppercase)
                val checkTask = tasks.register<CheckForbiddenPermissionsTask>(
                    "check${variantName}ForbiddenPermissions",
                ) {
                    group = "verification"
                    description = "Fails if the ${variant.name} merged manifest requests a forbidden permission."
                    mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                    forbiddenPermissions.add("android.permission.INTERNET")
                    forbiddenPermissions.add("android.permission.ACCESS_NETWORK_STATE")
                    report.set(layout.buildDirectory.file("reports/permissions/${variant.name}.txt"))
                }
                tasks.matching { it.name == "assemble$variantName" || it.name == "check" }
                    .configureEach { dependsOn(checkTask) }
            }
        }
    }
}
