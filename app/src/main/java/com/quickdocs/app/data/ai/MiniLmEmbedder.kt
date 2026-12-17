package com.quickdocs.app.data.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer
import kotlin.math.sqrt

object VectorCodec {
    const val EMBEDDING_DIM = 384

    fun toByteArray(vector: FloatArray): ByteArray {
        val buffer = ByteBuffer.allocate(vector.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in vector) {
            buffer.putFloat(v)
        }
        return buffer.array()
    }

    fun toFloatArray(bytes: ByteArray): FloatArray {
        val count = bytes.size / 4
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(count) { buffer.getFloat() }
    }

    fun dotProduct(a: FloatArray, b: FloatArray): Float {
        val len = minOf(a.size, b.size)
        var sum = 0f
        for (i in 0 until len) {
            sum += a[i] * b[i]
        }
        return sum
    }

    fun l2Normalize(vec: FloatArray): FloatArray {
        var normSq = 0.0
        for (v in vec) {
            normSq += (v * v).toDouble()
        }
        val norm = sqrt(normSq).toFloat()
        if (norm <= 1e-9f) return vec
        return FloatArray(vec.size) { i -> vec[i] / norm }
    }
}

/**
 * Runs sentence-transformers/all-MiniLM-L6-v2 (INT8 quantized ONNX) locally on-device.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MiniLmEmbedder(context: Context) {

    private val appContext = context.applicationContext
    private val inferDispatcher = Dispatchers.Default.limitedParallelism(1)

    @Volatile
    private var tokenizer: WordPieceTokenizer? = null

    @Volatile
    private var ortEnv: OrtEnvironment? = null

    @Volatile
    private var ortSession: OrtSession? = null

    private fun ensureInitialized() {
        if (ortSession != null && tokenizer != null) return
        synchronized(this) {
            if (tokenizer == null) {
                appContext.assets.open(VOCAB_ASSET).use { stream ->
                    tokenizer = WordPieceTokenizer.fromStream(stream)
                }
            }
            if (ortSession == null) {
                val modelFile = ensureModelFileOnDisk()
                val env = OrtEnvironment.getEnvironment()
                val opts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(2)
                    setInterOpNumThreads(1)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
                ortEnv = env
                ortSession = env.createSession(modelFile.absolutePath, opts)
            }
        }
    }

    private fun ensureModelFileOnDisk(): File {
        val targetDir = File(appContext.filesDir, "models/minilm").apply { mkdirs() }
        val targetFile = File(targetDir, "model_quantized.onnx")
        if (!targetFile.exists() || targetFile.length() == 0L) {
            appContext.assets.open(MODEL_ASSET).use { input ->
                targetFile.outputStream().use { out ->
                    input.copyTo(out)
                }
            }
        }
        return targetFile
    }

    suspend fun embed(text: String): FloatArray = withContext(inferDispatcher) {
        if (text.isBlank()) return@withContext FloatArray(VectorCodec.EMBEDDING_DIM)

        ensureInitialized()
        val tok = tokenizer!!
        val env = ortEnv!!
        val session = ortSession!!

        val encoded = tok.tokenize(text, maxSeqLen = MAX_SEQ_LEN)
        val seqLen = encoded.inputIds.size.toLong()
        val shape = longArrayOf(1L, seqLen)

        val inputIdsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(encoded.inputIds), shape)
        val maskTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(encoded.attentionMask), shape)
        val typeIdsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(encoded.tokenTypeIds), shape)

        try {
            val inputs = HashMap<String, OnnxTensor>(3)
            val expectedInputs = session.inputNames
            if ("input_ids" in expectedInputs) inputs["input_ids"] = inputIdsTensor
            if ("attention_mask" in expectedInputs) inputs["attention_mask"] = maskTensor
            if ("token_type_ids" in expectedInputs) inputs["token_type_ids"] = typeIdsTensor

            session.run(inputs).use { result ->
                val outputTensor = result[0] as OnnxTensor
                val shapeOut = outputTensor.info.shape
                val outSeqLen = shapeOut.getOrNull(1)?.toInt() ?: encoded.inputIds.size
                val hiddenDim = shapeOut.getOrNull(2)?.toInt() ?: VectorCodec.EMBEDDING_DIM
                val floatBuffer = outputTensor.floatBuffer
                return@withContext meanPoolAndNormalize(
                    floatBuffer = floatBuffer,
                    seqLen = outSeqLen,
                    hiddenDim = hiddenDim,
                    attentionMask = encoded.attentionMask,
                )
            }
        } finally {
            inputIdsTensor.close()
            maskTensor.close()
            typeIdsTensor.close()
        }
    }

    private fun meanPoolAndNormalize(
        floatBuffer: java.nio.FloatBuffer,
        seqLen: Int,
        hiddenDim: Int,
        attentionMask: LongArray,
    ): FloatArray {
        val pooled = FloatArray(hiddenDim)
        var maskSum = 0f

        for (t in 0 until seqLen) {
            val weight = attentionMask.getOrNull(t)?.toFloat() ?: 0f
            val baseOffset = t * hiddenDim
            if (weight > 0f) {
                maskSum += weight
                for (d in 0 until hiddenDim) {
                    pooled[d] += floatBuffer.get(baseOffset + d) * weight
                }
            }
        }

        val denom = maskSum.coerceAtLeast(1e-9f)
        for (d in 0 until hiddenDim) {
            pooled[d] /= denom
        }
        return VectorCodec.l2Normalize(pooled)
    }

    companion object {
        private const val MODEL_ASSET = "models/minilm/model_quantized.onnx"
        private const val VOCAB_ASSET = "models/minilm/vocab.txt"
        private const val MAX_SEQ_LEN = 256
    }
}
