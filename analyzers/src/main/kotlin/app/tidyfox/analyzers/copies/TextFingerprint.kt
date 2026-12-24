package app.tidyfox.analyzers.copies

import java.security.MessageDigest

/**
 * A short stand-in for a file's text: [key] is equal only for the same words
 * in the same order, and [minHash] is alike for texts that share most of
 * their five-word runs.
 */
class TextFingerprint private constructor(val key: String, val wordCount: Int, internal val minHash: IntArray) {

    companion object {
        /** [words] as [app.tidyfox.analyzers.wordsOf] splits them. Capitals do not matter. */
        fun of(words: List<String>): TextFingerprint {
            val lower = words.map { it.lowercase() }
            val digest = MessageDigest.getInstance("SHA-256")
            lower.forEach {
                digest.update(it.toByteArray())
                digest.update(0)
            }
            val key = digest.digest().joinToString("") { "%02x".format(it) }
            return TextFingerprint(key, words.size, minHash(shingles(lower)))
        }

        /** The hash of every run of five words. */
        internal fun shingles(lowerCaseWords: List<String>): Set<Long> {
            val hashes = LongArray(lowerCaseWords.size) { mix(lowerCaseWords[it].hashCode().toLong()) }
            val shingles = HashSet<Long>(hashes.size * 2)
            for (start in 0..hashes.size - RUN) {
                var hash = 0L
                for (i in start until start + RUN) hash = mix(hash * 31 + hashes[i])
                shingles += hash
            }
            return shingles
        }

        private fun minHash(shingles: Set<Long>): IntArray {
            val smallest = LongArray(HASHES) { Long.MAX_VALUE }
            for (shingle in shingles) {
                for (i in 0 until HASHES) {
                    val hash = (shingle * MULTIPLIERS[i] + OFFSETS[i]) ushr 32
                    if (hash < smallest[i]) smallest[i] = hash
                }
            }
            return IntArray(HASHES) { smallest[it].toInt() }
        }

        /** SplitMix64's finisher: spreads every input bit over the whole result. */
        private fun mix(value: Long): Long {
            var z = value + -0x61c8864680b583ebL
            z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
            z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
            return z xor (z ushr 31)
        }

        const val HASHES = 128
        private const val RUN = 5
        private val MULTIPLIERS = LongArray(HASHES) { mix(it + 1L) or 1L }
        private val OFFSETS = LongArray(HASHES) { mix(it + 1_000L) }
    }
}
