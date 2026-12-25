package app.tidyfox.buildlogic

import org.gradle.api.GradleException
import java.io.ByteArrayOutputStream
import java.lang.Character.UnicodeScript

/**
 * Leaves the word pieces of some writing systems out of a multilingual
 * embedding model. Its table has a row for each of 250,000 pieces and takes
 * most of the file. Rows that stay are copied as they are, so text in the
 * scripts that stay gets the same vector as from the whole model.
 */
internal class VocabularyTrimmer(private val scripts: Set<UnicodeScript>) {

    class Trimmed(val model: ByteArray, val vocabulary: ByteArray)

    fun trim(model: ByteArray, vocabulary: ByteArray): Trimmed {
        val pieces = ByteArrayOutputStream(vocabulary.size)
        val rows = ArrayList<Int>()
        // The model's marks: <s>, <pad>, </s>, <unk>.
        repeat(MARK_ROWS) { rows += it }
        var index = 0
        for (field in fields(vocabulary, 0, vocabulary.size)) {
            if (field.number == VOCABULARY_PIECE) {
                val piece = index++
                val isMark = piece < MARK_PIECES
                if (!isMark && !isWritten(vocabulary, field)) continue
                // A piece is one row further down than its place in the file.
                if (!isMark) rows += piece + 1
            }
            pieces.write(vocabulary, field.start, field.end - field.start)
        }
        return Trimmed(rewrite(model, rows), pieces.toByteArray())
    }

    /** Whether every letter of the piece belongs to a script that stays. */
    private fun isWritten(bytes: ByteArray, piece: Field): Boolean {
        val text = fields(bytes, piece.from, piece.end).first { it.number == PIECE_TEXT }
        return String(bytes, text.from, text.end - text.from, Charsets.UTF_8).codePoints()
            .allMatch { UnicodeScript.of(it) in scripts }
    }

    private fun rewrite(model: ByteArray, rows: List<Int>): ByteArray {
        val graph = fields(model, 0, model.size).single { it.number == MODEL_GRAPH }
        val table = fields(model, graph.from, graph.end).filter { it.number == GRAPH_TENSOR }.singleOrNull { tensor ->
            fields(model, tensor.from, tensor.end).any { it.number == TENSOR_NAME && String(model, it.from, it.end - it.from) == TABLE }
        } ?: throw GradleException("The model has no table named $TABLE")

        val newTable = replaceField(model, table) { out ->
            var dimension = 0
            for (field in fields(model, table.from, table.end)) when (field.number) {
                TENSOR_SIZE -> if (dimension++ == 0) out.varint(TENSOR_SIZE shl 3, rows.size) else out.write(model, field.start, field.end - field.start)
                TENSOR_DATA -> {
                    out.varint(TENSOR_DATA shl 3 or LENGTH_PREFIXED, rows.size * ROW_BYTES)
                    rows.forEach { out.write(model, field.from + it * ROW_BYTES, ROW_BYTES) }
                }
                else -> out.write(model, field.start, field.end - field.start)
            }
        }
        val newGraph = replaceField(model, graph) { out ->
            out.write(model, graph.from, table.start - graph.from)
            out.write(newTable)
            out.write(model, table.end, graph.end - table.end)
        }
        return model.copyOfRange(0, graph.start) + newGraph + model.copyOfRange(graph.end, model.size)
    }

    private fun replaceField(bytes: ByteArray, field: Field, content: (ByteArrayOutputStream) -> Unit): ByteArray {
        val body = ByteArrayOutputStream(field.end - field.from).also(content)
        return ByteArrayOutputStream(body.size() + 16).apply {
            varint(field.number shl 3 or LENGTH_PREFIXED, body.size())
            body.writeTo(this)
        }.toByteArray()
    }

    private fun ByteArrayOutputStream.varint(key: Int, value: Int) = listOf(key, value).forEach {
        var left = it
        while (left > 0x7F) {
            write(left and 0x7F or 0x80)
            left = left ushr 7
        }
        write(left)
    }

    /** One field of a protocol buffer: [start] is its key, [from] its content. */
    private class Field(val number: Int, val start: Int, val from: Int, val end: Int)

    private fun fields(bytes: ByteArray, from: Int, until: Int): Sequence<Field> = sequence {
        var at = from
        fun varint(): Int {
            var result = 0L
            var shift = 0
            while (true) {
                val b = bytes[at++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b >= 0) return result.toInt()
                shift += 7
            }
        }
        while (at < until) {
            val start = at
            val key = varint()
            var content = at
            when (key and 7) {
                0 -> varint()
                1 -> at += 8
                LENGTH_PREFIXED -> {
                    val length = varint()
                    content = at
                    at += length
                }
                5 -> at += 4
                else -> throw GradleException("Not a protocol buffer")
            }
            yield(Field(key ushr 3, start, content, at))
        }
    }

    private companion object {
        const val TABLE = "embeddings.word_embeddings.weight_quantized"
        const val ROW_BYTES = 384
        const val MARK_ROWS = 4
        const val MARK_PIECES = 3
        const val LENGTH_PREFIXED = 2

        // Field numbers of the ONNX and SentencePiece formats.
        const val MODEL_GRAPH = 7
        const val GRAPH_TENSOR = 5
        const val TENSOR_SIZE = 1
        const val TENSOR_NAME = 8
        const val TENSOR_DATA = 9
        const val VOCABULARY_PIECE = 1
        const val PIECE_TEXT = 1
    }
}
