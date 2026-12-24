package app.tidyfox.index

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TokenizerTest {

    /** File order gives the ids: piece n (from 0) has id n + 1. */
    private val tokenizer = tokenizerOf(
        "<unk>" to 0f, "<s>" to 0f, "</s>" to 0f,
        "\u2581" to -4f, "\u2581data" to -3f, "base" to -3f, "\u2581database" to -5f, "s" to -2f, "\u2581fi" to -3f, "le" to -3f,
        controls = 3,
    )

    @Test
    fun picksTheMostLikelySplitNotTheLongestPiece() {
        // "database" as one piece (-5) beats "data" + "base" (-6).
        assertThat(tokenizer.encode("databases").toList()).containsExactly(0, 7, 8, 2).inOrder()
    }

    @Test
    fun unifiesCompatibilityLettersAndSpaces() {
        assertThat(tokenizer.encode("\uFB01le\u00A0\n data").toList()).containsExactly(0, 9, 10, 5, 2).inOrder()
    }

    @Test
    fun aRunOfUnknownCharactersIsOneUnknownToken() {
        assertThat(tokenizer.encode("s\uD83D\uDE00\uD83D\uDE00s").toList()).containsExactly(0, 4, 8, 3, 8, 2).inOrder()
    }

    @Test
    fun aLongTextIsCutAndStillEnds() {
        val ids = tokenizer.encode("data ".repeat(50), limit = 10)

        assertThat(ids.size).isEqualTo(10)
        assertThat(ids.last()).isEqualTo(2)
    }

    @Test
    fun emptyTextHasOnlyTheMarks() {
        assertThat(tokenizer.encode("  ").toList()).containsExactly(0, 2).inOrder()
    }

    private fun tokenizerOf(vararg pieces: Pair<String, Float>, controls: Int): Tokenizer {
        val file = ByteArrayOutputStream()
        pieces.forEachIndexed { i, (text, score) ->
            val piece = ByteArrayOutputStream()
            val utf8 = text.toByteArray()
            piece.write(byteArrayOf(0x0A, utf8.size.toByte()) + utf8)
            piece.write(byteArrayOf(0x15) + ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(score).array())
            piece.write(byteArrayOf(0x18, if (i < controls) 3 else 1))
            file.write(byteArrayOf(0x0A, piece.size().toByte()) + piece.toByteArray())
        }
        return Tokenizer.read(file.toByteArray().inputStream())
    }
}
