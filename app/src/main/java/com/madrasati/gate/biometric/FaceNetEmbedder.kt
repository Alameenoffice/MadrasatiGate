package com.madrasati.gate.biometric

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.sqrt

data class FaceQualityReport(val ok: Boolean, val brightness: Float, val sharpness: Float, val reason: String = "")

internal object FaceNetEmbedder {
    private const val MODEL_FILE = "facenet_512.tflite"
    private val lock = Any()
    @Volatile private var interpreter: Interpreter? = null
    @Volatile var inputSize: Int = 160; private set
    @Volatile var embeddingDim: Int = 512; private set
    private var inputBuf: ByteBuffer? = null

    val isReady: Boolean get() = interpreter != null

    fun ensureLoaded(context: Context): Boolean {
        if (interpreter != null) return true
        synchronized(lock) {
            if (interpreter != null) return true
            return runCatching {
                val afd = context.applicationContext.assets.openFd(MODEL_FILE)
                val mapped = FileInputStream(afd.fileDescriptor).channel.map(
                    FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength
                )
                afd.close()
                val opts = Interpreter.Options().apply { setNumThreads(4); setUseXNNPACK(true) }
                val interp = Interpreter(mapped, opts)
                val inShape = interp.getInputTensor(0).shape()
                val outShape = interp.getOutputTensor(0).shape()
                if (inShape.size >= 3 && inShape[1] > 0) inputSize = inShape[1]
                if (outShape.isNotEmpty() && outShape.last() > 0) embeddingDim = outShape.last()
                inputBuf = ByteBuffer.allocateDirect(4 * inputSize * inputSize * 3).order(ByteOrder.nativeOrder())
                interpreter = interp
                true
            }.getOrDefault(false)
        }
    }

    fun checkQuality(bmp: Bitmap, strict: Boolean): FaceQualityReport {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val gray = FloatArray(w * h); var sum = 0f
        for (i in px.indices) {
            val c = px[i]
            val y = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
            gray[i] = y; sum += y
        }
        val bright = sum / max(1, px.size)
        var lapSq = 0f; var cnt = 0
        for (y in 2 until h - 2 step 2) for (x in 2 until w - 2 step 2) {
            val idx = y * w + x
            val lap = 4f * gray[idx] - gray[idx - 1] - gray[idx + 1] - gray[idx - w] - gray[idx + w]
            lapSq += lap * lap; cnt++
        }
        val sharp = sqrt(lapSq / max(1, cnt))
        val minB = if (strict) 34f else 24f; val maxB = if (strict) 232f else 244f; val minS = if (strict) 5.5f else 3.5f
        return when {
            bright < minB -> FaceQualityReport(false, bright, sharp, "الإضاءة خافتة جداً — اقترب من الضوء")
            bright > maxB -> FaceQualityReport(false, bright, sharp, "الإضاءة ساطعة جداً — تجنّب الضوء المباشر")
            sharp < minS -> FaceQualityReport(false, bright, sharp, "ثبّت وجهك قليلاً (الصورة مهتزة)")
            else -> FaceQualityReport(true, bright, sharp)
        }
    }

    fun embedWithMirror(aligned: Bitmap): FloatArray? {
        val interp = interpreter ?: return null
        synchronized(lock) {
            val s = inputSize
            val bmp = if (aligned.width == s && aligned.height == s) aligned else Bitmap.createScaledBitmap(aligned, s, s, true)
            val px = IntArray(s * s); bmp.getPixels(px, 0, s, 0, 0, s, s)
            if (bmp !== aligned) bmp.recycle()
            val v1 = runSingle(interp, px, s, false)
            val v2 = runSingle(interp, px, s, true)
            val out = FloatArray(embeddingDim) { i -> v1[i] + v2[i] }
            return if (l2Norm(out)) out else null
        }
    }

    private fun runSingle(interp: Interpreter, px: IntArray, s: Int, flipX: Boolean): FloatArray {
        val total = s * s * 3; val vals = FloatArray(total); var sum = 0.0; var k = 0
        for (y in 0 until s) {
            val row = y * s
            for (x in 0 until s) {
                val c = px[row + if (flipX) (s - 1 - x) else x]
                val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
                vals[k++] = r; vals[k++] = g; vals[k++] = b; sum += r + g + b
            }
        }
        val mean = (sum / total).toFloat(); var sq = 0.0
        for (i in 0 until total) { val d = vals[i] - mean; sq += d * d }
        val std = max(sqrt(sq / total).toFloat(), 1f / sqrt(total.toFloat()))
        val buf = inputBuf!!.apply { rewind() }
        for (i in 0 until total) buf.putFloat((vals[i] - mean) / std)
        val out = Array(1) { FloatArray(embeddingDim) }
        interp.run(buf, out)
        l2Norm(out[0])
        return out[0]
    }

    private fun l2Norm(v: FloatArray): Boolean {
        var sq = 0f
        for (x in v) { if (!x.isFinite()) return false; sq += x * x }
        val n = sqrt(sq); if (n < 1e-6f) return false
        for (i in v.indices) v[i] /= n
        return true
    }
}
