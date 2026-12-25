package app.tidyfox.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.lang.Character.UnicodeScript
import java.net.URI
import java.security.MessageDigest

/**
 * Fetches model files at build time and packs them as assets, because they
 * are too large for the repository. The app itself has no network access.
 * Every file must match its pinned SHA-256, so a changed or damaged download
 * fails the build. The model is then cut down to the [scripts] it needs.
 */
@CacheableTask
abstract class DownloadModelTask : DefaultTask() {

    /** Where the files live; pin it to one revision. */
    @get:Input
    abstract val baseUrl: Property<String>

    /** Asset name to "path below [baseUrl]|sha256". */
    @get:Input
    abstract val files: MapProperty<String, String>

    /** Writing systems the model has to read, by their Unicode names; text in others is found by word only. */
    @get:Input
    abstract val scripts: SetProperty<String>

    /** Asset name of the model, then of its vocabulary. */
    @get:Input
    abstract val trimmed: ListProperty<String>

    /** Kept outside the build folder, so a clean build does not download again. */
    @get:Internal
    abstract val downloadCache: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun fetch() {
        val assets = outputDir.get().asFile.apply {
            deleteRecursively()
            mkdirs()
        }
        for ((name, source) in files.get()) {
            val (path, sha256) = source.split('|')
            val cached = downloadCache.get().file(sha256).asFile
            if (!cached.exists() || sha256Of(cached) != sha256) download("${baseUrl.get()}/$path", cached, sha256)
            cached.copyTo(File(assets, name))
        }
        val (model, vocabulary) = trimmed.get().map { File(assets, it) }
        val result = VocabularyTrimmer(scripts.get().mapTo(HashSet(), UnicodeScript::valueOf)).trim(model.readBytes(), vocabulary.readBytes())
        model.writeBytes(result.model)
        vocabulary.writeBytes(result.vocabulary)
    }

    private fun download(url: String, target: File, sha256: String) {
        logger.lifecycle("Downloading $url")
        target.parentFile.mkdirs()
        val part = File.createTempFile("model", ".part", target.parentFile)
        try {
            val connection = URI(url).toURL().openConnection().apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }
            connection.getInputStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            val actual = sha256Of(part)
            if (actual != sha256) throw GradleException("$url has SHA-256 $actual, expected $sha256")
            part.copyTo(target, overwrite = true)
        } finally {
            part.delete()
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TIMEOUT_MS = 60_000
    }
}
