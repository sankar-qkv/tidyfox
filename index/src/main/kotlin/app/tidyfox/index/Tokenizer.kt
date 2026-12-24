package app.tidyfox.index

import java.io.InputStream
import java.text.Normalizer

/**
 * Splits text into the word pieces the embedding model was trained on
 * (SentencePiece "unigram": the split whose pieces are most likely
 * together). Reads the model's own vocabulary file.
 *
 * The 250,000 pieces are kept in flat arrays with a hash table over them
 * rather than in a map of strings, which would take several times the memory.
 */
internal class Tokenizer private constructor(
    private val chars: CharArray,
    /** Piece i is chars[starts[i] until starts[i + 1]]. */
    private val starts: IntArray,
    private val scores: FloatArray,
) {
    private val table = IntArray(Integer.highestOneBit(scores.size * 2) * 2)
    private val maxPieceLength: Int
    private val unknownScore: Float

    init {
        var longest = 0
        var lowest = 0f
        for (piece in scores.indices) {
            val length = starts[piece + 1] - starts[piece]
            if (length == 0) continue
            longest = maxOf(longest, length)
            lowest = minOf(lowest, scores[piece])
            var hash = 0
            for (i in starts[piece] until starts[piece + 1]) hash = hash * HASH_STEP + chars[i].code
            var slot = slotOf(hash)
            while (table[slot] != 0) slot = (slot + 1) and (table.size - 1)
            table[slot] = piece + 1
        }
        maxPieceLength = longest
        unknownScore = lowest - UNKNOWN_PENALTY
    }

    /** Model input ids for [text], with the start and end marks, at most [limit] in all. */
    fun encode(text: String, limit: Int = MAX_TOKENS): IntArray {
        val out = IntArray(limit)
        out[0] = START
        var size = 1
        for (word in normalize(text).splitToSequence(' ')) {
            if (word.isEmpty()) continue
            for (id in split(SPACE_MARK + word)) {
                if (size == limit - 1) break
                out[size++] = id
            }
            if (size == limit - 1) break
        }
        out[size++] = END
        return out.copyOf(size)
    }

    /** The best split of one word: best[i] is the score of the best way to write its first i characters. */
    private fun split(word: String): List<Int> {
        val best = FloatArray(word.length + 1) { Float.NEGATIVE_INFINITY }
        val cameFrom = IntArray(word.length + 1)
        val pieceAt = IntArray(word.length + 1)
        best[0] = 0f
        var start = 0
        while (start < word.length) {
            val step = Character.charCount(word.codePointAt(start))
            var hash = 0
            var stepKnown = false
            for (end in start + 1..minOf(word.length, start + maxPieceLength)) {
                hash = hash * HASH_STEP + word[end - 1].code
                val piece = find(word, start, end, hash)
                if (piece < 0) continue
                if (end == start + step) stepKnown = true
                val score = best[start] + scores[piece]
                if (score > best[end]) {
                    best[end] = score
                    cameFrom[end] = start
                    pieceAt[end] = piece
                }
            }
            val next = start + step
            if (!stepKnown && best[start] + unknownScore > best[next]) {
                best[next] = best[start] + unknownScore
                cameFrom[next] = start
                pieceAt[next] = UNKNOWN_PIECE
            }
            start = next
        }
        val ids = ArrayList<Int>()
        var end = word.length
        while (end > 0) {
            val id = if (pieceAt[end] == UNKNOWN_PIECE) UNKNOWN else pieceAt[end] + ID_OFFSET
            // A run of unknown characters is one unknown token.
            if (id != UNKNOWN || ids.lastOrNull() != UNKNOWN) ids += id
            end = cameFrom[end]
        }
        ids.reverse()
        return ids
    }

    private fun find(word: String, start: Int, end: Int, hash: Int): Int {
        var slot = slotOf(hash)
        while (table[slot] != 0) {
            val piece = table[slot] - 1
            if (matches(piece, word, start, end)) return piece
            slot = (slot + 1) and (table.size - 1)
        }
        return -1
    }

    private fun matches(piece: Int, word: String, start: Int, end: Int): Boolean {
        val from = starts[piece]
        if (starts[piece + 1] - from != end - start) return false
        for (i in 0 until end - start) if (chars[from + i] != word[start + i]) return false
        return true
    }

    /** Multiplying spreads similar words apart; without it their entries pile up and every lookup crawls. */
    private fun slotOf(hash: Int): Int {
        val mixed = hash * -0x61c88647
        return (mixed xor (mixed ushr 16)) and (table.size - 1)
    }

    companion object {
        /** The model reads no more than this; the end of a longer text is left out. */
        const val MAX_TOKENS = 512

        // The model numbers its vocabulary <s>, <pad>, </s>, <unk>, then the file's pieces from the fourth on.
        private const val START = 0
        private const val END = 2
        private const val UNKNOWN = 3
        private const val ID_OFFSET = 1
        private const val UNKNOWN_PIECE = -1
        private const val UNKNOWN_PENALTY = 10f
        private const val SPACE_MARK = "\u2581"
        private const val HASH_STEP = 31

        /** Same clean-up the model was trained with: compatibility forms unified, control marks out, one kind of space. */
        private fun normalize(text: String): String {
            val unified = Normalizer.normalize(text, Normalizer.Form.NFKC)
            val out = StringBuilder(unified.length)
            for (c in unified) {
                when {
                    c.isWhitespace() || c in ZERO_WIDTH_SPACES -> out.append(' ')
                    !c.isISOControl() -> out.append(c)
                }
            }
            return out.toString()
        }

        private const val ZERO_WIDTH_SPACES = "\u200B\u200E\u200F\uFEFF"

        /** Reads a SentencePiece model file: a protocol buffer whose field 1 repeats { 1: piece, 2: score, 3: type }. */
        fun read(input: InputStream): Tokenizer {
            val bytes = input.readBytes()
            val text = StringBuilder(bytes.size / 3)
            val starts = ArrayList<Int>()
            val scores = ArrayList<Float>()
            val reader = ProtoReader(bytes)
            while (!reader.atEnd) {
                val field = reader.tag()
                if (field != FIELD_PIECE) {
                    reader.skip()
                    continue
                }
                val end = reader.length() + reader.position
                var piece = ""
                var score = 0f
                var type = TYPE_NORMAL
                while (reader.position < end) {
                    when (reader.tag()) {
                        1 -> piece = reader.string()
                        2 -> score = reader.float()
                        3 -> type = reader.varint()
                        else -> reader.skip()
                    }
                }
                starts += text.length
                // Marks such as <s> keep their number but never match text.
                if (type == TYPE_NORMAL) text.append(piece)
                scores += score
            }
            starts += text.length
            require(scores.size > 1) { "not a SentencePiece model" }
            return Tokenizer(CharArray(text.length) { text[it] }, starts.toIntArray(), scores.toFloatArray())
        }

        private const val FIELD_PIECE = 1
        private const val TYPE_NORMAL = 1
    }
}

/** Just enough of the protocol buffer format to read a vocabulary file. */
private class ProtoReader(private val bytes: ByteArray) {
    var position = 0
        private set
    private var wireType = 0

    val atEnd: Boolean get() = position >= bytes.size

    fun tag(): Int {
        val key = varint()
        wireType = key and 7
        return key ushr 3
    }

    fun varint(): Int {
        var result = 0L
        var shift = 0
        while (true) {
            val b = bytes[position++].toInt()
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b >= 0) return result.toInt()
            shift += 7
        }
    }

    fun length(): Int = varint()

    fun string(): String {
        val size = length()
        return String(bytes, position, size, Charsets.UTF_8).also { position += size }
    }

    fun float(): Float {
        var bits = 0
        for (i in 0 until 4) bits = bits or ((bytes[position++].toInt() and 0xFF) shl (8 * i))
        return Float.fromBits(bits)
    }

    fun skip() {
        when (wireType) {
            0 -> varint()
            1 -> position += 8
            2 -> { val size = length(); position += size }
            5 -> position += 4
            else -> error("unexpected wire type $wireType")
        }
    }
}
