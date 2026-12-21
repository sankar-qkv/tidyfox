package app.tidyfox.extract

import java.io.File

/** The files built by extract/fixtures/make_fixtures.py. */
internal object Fixtures {
    fun file(name: String): File = File(checkNotNull(javaClass.classLoader?.getResource("fixtures/$name")) { name }.toURI())

    fun source(name: String) = DocumentSource.of(file(name))

    /** The same bytes with no file behind them, as a picked-folder document arrives. */
    fun streamOnly(name: String): DocumentSource {
        val bytes = file(name).readBytes()
        return DocumentSource(file = null) { bytes.inputStream() }
    }
}
