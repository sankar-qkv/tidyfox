package app.tidyfox.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Fails the build if the merged manifest (the app's manifest plus every
 * library's) requests a forbidden permission. This is what backs the promise
 * "Tidyfox has no INTERNET permission": a library cannot sneak it in.
 */
@CacheableTask
abstract class CheckForbiddenPermissionsTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val forbiddenPermissions: SetProperty<String>

    /** Written on success so Gradle can skip the task when nothing changed. */
    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val requested = requestedPermissions()
        val violations = requested.intersect(forbiddenPermissions.get())
        if (violations.isNotEmpty()) {
            throw GradleException(
                "The merged manifest requests forbidden permission(s): ${violations.sorted().joinToString()}.\n" +
                    "Tidyfox must work fully offline. Find the library that adds it in " +
                    "build/outputs/logs/manifest-merger-*-report.txt and remove it, or add " +
                    "tools:node=\"remove\" for it in app/src/main/AndroidManifest.xml."
            )
        }
        report.get().asFile.writeText(
            "OK: none of ${forbiddenPermissions.get().sorted()} requested.\n" +
                "Requested permissions:\n" + requested.sorted().joinToString("\n") { "  $it" } + "\n"
        )
    }

    private fun requestedPermissions(): Set<String> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val document = factory.newDocumentBuilder().parse(mergedManifest.get().asFile)
        return PERMISSION_TAGS.flatMap { tag ->
            val nodes = document.getElementsByTagName(tag)
            (0 until nodes.length).map { index ->
                nodes.item(index).attributes.getNamedItemNS(ANDROID_NS, "name").nodeValue
            }
        }.toSet()
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        val PERMISSION_TAGS = listOf("uses-permission", "uses-permission-sdk-23")
    }
}
