package com.madrasati.gate.biometric

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.madrasati.gate.data.BiometricProfile
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class FaceAnalysisResult(
    val faceDetected: Boolean,
    val isLiveAndCentered: Boolean,
    val statusHint: String,
    val vector: FloatArray? = null,
    val eyesOpenProb: Float = 0f
)

data class FaceMatchResult(val profile: BiometricProfile, val similarity: Float)

object FaceRecognitionEngine {
    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.22f)
            .build()
    )

    fun rotateAndMirrorBitmap(src: Bitmap, rot: Int, isFront: Boolean): Bitmap {
        val m = Matrix()
        if (rot != 0) m.postRotate(rot.toFloat())
        if (isFront) m.postScale(-1f, 1f)
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    suspend fun analyzeFrame(bitmap: Bitmap): FaceAnalysisResult {
        val faces = detectFaces(bitmap)
        if (faces.isEmpty()) return FaceAnalysisResult(false, false, "قف أمام الكاميرا لتسجيل حضورك")
        val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }!!
        if (face.boundingBox.width() < bitmap.width * 0.18f) return FaceAnalysisResult(true, false, "اقترب قليلاً من الكاميرا")
        if (abs(face.headEulerAngleY) > 22f || abs(face.headEulerAngleZ) > 20f) return FaceAnalysisResult(true, false, "انظر مباشرةً إلى الكاميرا")
        val eyesOpen = ((face.leftEyeOpenProbability ?: 0.8f) + (face.rightEyeOpenProbability ?: 0.8f)) / 2f
        val vec = extractHybridVector(bitmap, face) ?: return FaceAnalysisResult(true, false, "اضبط الإضاءة وموضع الوجه")
        return FaceAnalysisResult(true, true, "تم التقاط الوجه بنجاح", vec, eyesOpen)
    }

    private suspend fun detectFaces(bitmap: Bitmap): List<Face> = suspendCancellableCoroutine { cont ->
        detector.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
            .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
    }

    private fun extractHybridVector(src: Bitmap, face: Face): FloatArray? {
        val b = face.boundingBox
        val px = (b.width() * 0.08f).toInt(); val py = (b.height() * 0.08f).toInt()
        val l = max(0, b.left + px); val t = max(0, b.top + py)
        val w = min(src.width, b.right - px) - l; val h = min(src.height, b.bottom - py) - t
        if (w < 32 || h < 32) return null

        val crop = Bitmap.createBitmap(src, l, t, w, h)
        val sc = Bitmap.createScaledBitmap(crop, 16, 16, true)
        val gray = FloatArray(256); var sum = 0f
        for (y in 0 until 16) for (x in 0 until 16) {
            val c = sc.getPixel(x, y)
            val g = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
            gray[y * 16 + x] = g; sum += g
        }
        val mean = sum / 256f; var vSum = 0f
        for (i in 0 until 256) { val d = gray[i] - mean; vSum += d * d }
        val std = max(1f, sqrt(vSum / 256f))
        for (i in 0 until 256) gray[i] = (gray[i] - mean) / std

        val app = FloatArray(128); var idx = 0
        for (cy in 0 until 8) for (cx in 0 until 8) {
            val x0 = cx * 2; val y0 = cy * 2
            val p00 = gray[y0 * 16 + x0]; val p01 = gray[y0 * 16 + x0 + 1]
            val p10 = gray[(y0 + 1) * 16 + x0]; val p11 = gray[(y0 + 1) * 16 + x0 + 1]
            app[idx++] = (p00 + p01 + p10 + p11) * 0.25f
            app[idx++] = ((p01 - p00) + (p11 - p10)) * 0.5f + ((p10 - p00) + (p11 - p01)) * 0.5f
        }
        l2Norm(app)

        val geo = FloatArray(16)
        val lEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        if (lEye != null && rEye != null) {
            val dist = max(1f, hyp(rEye.x - lEye.x, rEye.y - lEye.y))
            val mx = (lEye.x + rEye.x) * 0.5f; val my = (lEye.y + rEye.y) * 0.5f
            val pts = listOf(FaceLandmark.NOSE_BASE, FaceLandmark.MOUTH_LEFT, FaceLandmark.MOUTH_RIGHT, FaceLandmark.MOUTH_BOTTOM, FaceLandmark.LEFT_CHEEK, FaceLandmark.RIGHT_CHEEK)
            var g = 0
            pts.forEach { lm -> face.getLandmark(lm)?.position?.let { pt -> if (g + 1 < 12) { geo[g++] = (pt.x - mx) / dist; geo[g++] = (pt.y - my) / dist } } }
            geo[14] = b.width().toFloat() / max(1f, b.height().toFloat())
            geo[15] = dist / max(1f, b.width().toFloat())
            l2Norm(geo)
        }

        val out = FloatArray(144)
        for (i in 0 until 128) out[i] = app[i] * 0.78f
        for (i in 0 until 16) out[128 + i] = geo[i] * 0.22f
        l2Norm(out); crop.recycle(); sc.recycle()
        return out
    }

    private fun hyp(dx: Float, dy: Float): Float = sqrt(dx * dx + dy * dy)
    private fun l2Norm(v: FloatArray) { var s = 0f; for (x in v) s += x * x; val n = sqrt(s); if (n > 1e-6f) for (i in v.indices) v[i] /= n }

    fun findBestMatch(query: FloatArray, profiles: Collection<BiometricProfile>, threshold: Float = 0.80f): FaceMatchResult? {
        var best: BiometricProfile? = null; var bestSim = -1f
        for (p in profiles) for (v in p.faceVectors) {
            if (v.size != query.size) continue
            var dot = 0f; for (i in query.indices) dot += query[i] * v[i]
            if (dot > bestSim) { bestSim = dot; best = p }
        }
        return if (best != null && bestSim >= threshold) FaceMatchResult(best, bestSim) else null
    }
}
