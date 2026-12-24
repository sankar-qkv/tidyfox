package app.tidyfox.index

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Turns text into a vector; texts with similar meaning get vectors that point the same way. */
internal interface Embedder {
    /** A piece of a document. */
    fun passage(text: String): Embedding

    /** What a person typed into search. */
    fun query(text: String): Embedding

    /** Frees the model's memory; it is loaded again when next needed. */
    fun close()
}

/** A unit-length vector as signed bytes; multiply by [scale] for the real values. */
internal class Embedding(val vector: ByteArray, val scale: Float) {
    companion object {
        const val SIZE = 384

        /** Scales [values] to unit length, then to bytes. The rounding does not change what search finds. */
        fun of(values: FloatArray): Embedding {
            var squares = 0.0
            var largest = 0f
            for (v in values) {
                squares += v * v
                largest = max(largest, abs(v))
            }
            if (largest == 0f) return Embedding(ByteArray(values.size), 0f)
            val step = largest / Byte.MAX_VALUE
            return Embedding(ByteArray(values.size) { (values[it] / step).roundToInt().toByte() }, step / sqrt(squares).toFloat())
        }
    }
}

/**
 * multilingual-E5-small on ONNX Runtime, on the phone's processor. The model
 * is mapped from the APK, so it is neither copied to storage nor held twice.
 * Blocking; calls take turns.
 */
internal class E5Embedder(private val context: Context, private val threads: Int) : Embedder {

    private class Loaded(val session: OrtSession, val tokenizer: Tokenizer)

    private val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private var loaded: Loaded? = null

    // The model was trained with these two prefixes and needs them.
    override fun passage(text: String): Embedding = embed("passage: $text")

    override fun query(text: String): Embedding = embed("query: $text")

    @Synchronized
    override fun close() {
        loaded?.session?.close()
        loaded = null
    }

    @Synchronized
    private fun embed(text: String): Embedding {
        val model = loaded ?: load().also { loaded = it }
        val ids = model.tokenizer.encode(text)
        val shape = longArrayOf(1, ids.size.toLong())
        val sum = FloatArray(Embedding.SIZE)
        tensor(LongArray(ids.size) { ids[it].toLong() }, shape).use { input ->
            tensor(LongArray(ids.size) { 1L }, shape).use { mask ->
                tensor(LongArray(ids.size), shape).use { types ->
                    val inputs = mapOf("input_ids" to input, "attention_mask" to mask, "token_type_ids" to types)
                    model.session.run(inputs).use { result ->
                        // One vector per token; their average is the text's vector.
                        val tokens = (result[0] as OnnxTensor).floatBuffer
                        repeat(ids.size) { for (i in sum.indices) sum[i] += tokens.get() }
                    }
                }
            }
        }
        return Embedding.of(sum)
    }

    private fun tensor(values: LongArray, shape: LongArray) = OnnxTensor.createTensor(environment, LongBuffer.wrap(values), shape)

    private fun load(): Loaded {
        val tokenizer = context.assets.open(VOCABULARY).use(Tokenizer::read)
        val session = context.assets.openFd(MODEL).use { asset ->
            asset.createInputStream().use { stream ->
                val model = stream.channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length)
                OrtSession.SessionOptions().use { options ->
                    options.setIntraOpNumThreads(threads)
                    environment.createSession(model, options)
                }
            }
        }
        return Loaded(session, tokenizer)
    }

    companion object {
        private const val MODEL = "e5-small.onnx"
        private const val VOCABULARY = "e5-small.spm"

        /** With the app open: the phone's two fast cores. */
        const val FOREGROUND_THREADS = 2

        /** In the background Android usually allows only the slow cores, commonly four. */
        const val BACKGROUND_THREADS = 4
    }
}
