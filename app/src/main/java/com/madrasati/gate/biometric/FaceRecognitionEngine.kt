package com.madrasati.gate.biometric

import android.graphics.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.*
import com.madrasati.gate.data.BiometricProfile
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.*

enum class FacePoseStep(val title: String, val hint: String) {
    FRONT("1/5 • أمام", "انظر مباشرةً إلى منتصف الدائرة"),
    RIGHT("2/5 • يمين", "أدر رأسك ببطء نحو اليمين"),
    LEFT("3/5 • يسار", "أدر رأسك ببطء نحو اليسار"),
    UP("4/5 • أعلى", "ارفع رأسك قليلاً للأعلى"),
    DOWN("5/5 • أسفل", "اخفض رأسك قليلاً للأسفل")
}

data class FaceAnalysisResult(
    val faceDetected: Boolean,
    val isLiveAndCentered: Boolean,
    val statusHint: String,
    val vector: FloatArray? = null,
    val eyesOpenProb: Float = 0f,
    val screenYaw: Float = 0f,
    val pitch: Float = 0f,
    val roll: Float = 0f,
    val faceWidthRatio: Float = 0f
)

data class FaceMatchResult(val profile: BiometricProfile, val similarity: Float)

object FaceRecognitionEngine {
    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.18f).build()
    )

    fun rotateAndMirrorBitmap(src: Bitmap, rot: Int, isFront: Boolean): Bitmap {
        val m = Matrix()
        if (rot != 0) m.postRotate(rot.toFloat())
        if (isFront) m.postScale(-1f, 1f)
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    fun matchesPose(r: FaceAnalysisResult, step: FacePoseStep): Boolean {
        if (!r.faceDetected || r.vector == null || r.faceWidthRatio < 0.19f) return false
        return when (step) {
            FacePoseStep.FRONT -> abs(r.screenYaw) <= 10f && abs(r.pitch) <= 12f && abs(r.roll) <= 14f
            FacePoseStep.RIGHT -> r.screenYaw in 11f..40f && abs(r.pitch) <= 22f
            FacePoseStep.LEFT -> r.screenYaw in -40f..-11f && abs(r.pitch) <= 22f
            FacePoseStep.UP -> r.pitch in 9f..35f && abs(r.screenYaw) <= 22f
            FacePoseStep.DOWN -> r.pitch in -35f..-8f && abs(r.screenYaw) <= 22f
        }
    }

    suspend fun analyzeFrame(bitmap: Bitmap, forEnrollment: Boolean = false): FaceAnalysisResult {
        val faces = detectFaces(bitmap)
        if (faces.isEmpty()) return FaceAnalysisResult(false, false, "قف أمام الكاميرا لتسجيل حضورك")
        val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }!!
        val ratio = face.boundingBox.width().toFloat() / max(1, bitmap.width)
        val lEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
        val rawYaw = face.headEulerAngleY; val pitch = face.headEulerAngleX; val roll = face.headEulerAngleZ
        val screenYaw = if (lEye != null && rEye != null && nose != null) {
            val s = if (nose.x >= (lEye.x + rEye.x) * 0.5f) 1f else -1f
            s * abs(rawYaw)
        } else rawYaw
        if (ratio < 0.17f) return FaceAnalysisResult(true, false, "اقترب قليلاً من الكاميرا", screenYaw = screenYaw, pitch = pitch, roll = roll, faceWidthRatio = ratio)
        val maxY = if (forEnrollment) 42f else 28f; val maxP = if (forEnrollment) 38f else 24f; val maxR = if (forEnrollment) 28f else 22f
        if (abs(rawYaw) > maxY || abs(pitch) > maxP || abs(roll) > maxR) {
            return FaceAnalysisResult(true, false, "وجّه وجهك نحو الكاميرا", screenYaw = screenYaw, pitch = pitch, roll = roll, faceWidthRatio = ratio)
        }
        val eyesOpen = ((face.leftEyeOpenProbability ?: 0.8f) + (face.rightEyeOpenProbability ?: 0.8f)) / 2f
        val vec = extractAlignedVector(bitmap, face) ?: return FaceAnalysisResult(true, false, "اضبط الإضاءة وموضع الوجه", screenYaw = screenYaw, pitch = pitch, roll = roll, faceWidthRatio = ratio)
        return FaceAnalysisResult(true, true, "تم التقاط الملامح", vec, eyesOpen, screenYaw, pitch, roll, ratio)
    }

    private suspend fun detectFaces(bitmap: Bitmap): List<Face> = suspendCancellableCoroutine { cont ->
        detector.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
            .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
    }

    private fun alignedCrop48(src: Bitmap, face: Face): Pair<Bitmap, Float>? {
        val lE = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rE = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val out = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        if (lE != null && rE != null) {
            val e1 = if (lE.x <= rE.x) lE else rE; val e2 = if (lE.x <= rE.x) rE else lE
            val dx = e2.x - e1.x; val dy = e2.y - e1.y; val d = hypot(dx, dy)
            if (d >= 12f) {
                val ang = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                val sc = (48f * 0.44f) / d
                val m = Matrix().apply {
                    postTranslate(-(e1.x + e2.x) * 0.5f, -(e1.y + e2.y) * 0.5f)
                    postRotate(-ang); postScale(sc, sc); postTranslate(24f, 16.8f)
                }
                Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
                return out to ang
            }
        }
        val b = face.boundingBox; val l = max(0, b.left); val t = max(0, b.top)
        val w = min(src.width, b.right) - l; val h = min(src.height, b.bottom) - t
        if (w < 24 || h < 24) { out.recycle(); return null }
        Canvas(out).drawBitmap(src, Rect(l, t, l + w, t + h), Rect(0, 0, 48, 48), Paint(Paint.FILTER_BITMAP_FLAG))
        return out to 0f
    }

    private fun extractAlignedVector(src: Bitmap, face: Face): FloatArray? {
        val (bmp, angDeg) = alignedCrop48(src, face) ?: return null
        val n = 48; val g = FloatArray(n * n); val sat = FloatArray((n + 1) * (n + 1))
        for (y in 0 until n) for (x in 0 until n) {
            val c = bmp.getPixel(x, y)
            val v = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
            g[y * n + x] = v
            sat[(y + 1) * (n + 1) + (x + 1)] = v + sat[y * (n + 1) + (x + 1)] + sat[(y + 1) * (n + 1) + x] - sat[y * (n + 1) + x]
        }
        bmp.recycle()
        val norm = FloatArray(n * n); var sq = 0f
        for (y in 0 until n) for (x in 0 until n) {
            val x0 = max(0, x - 3); val x1 = min(n - 1, x + 3); val y0 = max(0, y - 3); val y1 = min(n - 1, y + 3)
            val sum = sat[(y1 + 1) * (n + 1) + (x1 + 1)] - sat[y0 * (n + 1) + (x1 + 1)] - sat[(y1 + 1) * (n + 1) + x0] + sat[y0 * (n + 1) + x0]
            val d = g[y * n + x] - sum / ((x1 - x0 + 1) * (y1 - y0 + 1))
            norm[y * n + x] = d; sq += d * d
        }
        val std = max(1f, sqrt(sq / (n * n))); for (i in norm.indices) norm[i] /= std
        val hog = FloatArray(128)
        for (cy in 0 until 4) for (cx in 0 until 4) {
            val bins = FloatArray(8)
            for (y in max(1, cy * 12) until min(n - 1, (cy + 1) * 12)) for (x in max(1, cx * 12) until min(n - 1, (cx + 1) * 12)) {
                val gx = norm[y * n + x + 1] - norm[y * n + x - 1]; val gy = norm[(y + 1) * n + x] - norm[(y - 1) * n + x]
                var a = atan2(gy, gx); if (a < 0f) a += PI.toFloat()
                bins[((a / PI.toFloat()) * 8f).toInt().coerceIn(0, 7)] += hypot(gx, gy)
            }
            val m = bins.sum() / 8f; for (k in 0 until 8) bins[k] -= m; l2Norm(bins)
            System.arraycopy(bins, 0, hog, (cy * 4 + cx) * 8, 8)
        }
        l2Norm(hog)
        val patch = FloatArray(36)
        for (py in 0 until 6) for (px in 0 until 6) {
            var s = 0f; for (y in py * 8 until (py + 1) * 8) for (x in px * 8 until (px + 1) * 8) s += norm[y * n + x]
            patch[py * 6 + px] = s / 64f
        }
        val pm = patch.sum() / 36f; for (i in patch.indices) patch[i] -= pm; l2Norm(patch)
        val geo = FloatArray(28)
        val lE = face.getLandmark(FaceLandmark.LEFT_EYE)?.position; val rE = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        if (lE != null && rE != null) {
            val d = max(1f, hypot(rE.x - lE.x, rE.y - lE.y)); val mx = (lE.x + rE.x) * 0.5f; val my = (lE.y + rE.y) * 0.5f
            val rad = -Math.toRadians(angDeg.toDouble()); val cs = cos(rad).toFloat(); val sn = sin(rad).toFloat()
            val refs = listOf(FaceLandmark.NOSE_BASE to (0f to 0.58f), FaceLandmark.MOUTH_LEFT to (-0.38f to 1.04f), FaceLandmark.MOUTH_RIGHT to (0.38f to 1.04f), FaceLandmark.MOUTH_BOTTOM to (0f to 1.16f), FaceLandmark.LEFT_CHEEK to (-0.62f to 0.52f), FaceLandmark.RIGHT_CHEEK to (0.62f to 0.52f))
            var gi = 0
            refs.forEach { (lm, def) -> face.getLandmark(lm)?.position?.let { pt -> val rx = (pt.x - mx) * cs - (pt.y - my) * sn; val ry = (pt.x - mx) * sn + (pt.y - my) * cs; geo[gi++] = rx / d - def.first; geo[gi++] = ry / d - def.second } }
            geo[24] = face.boundingBox.width().toFloat() / max(1f, face.boundingBox.height().toFloat()) - 0.85f
            geo[25] = d / max(1f, face.boundingBox.width().toFloat()) - 0.44f
            l2Norm(geo)
        }
        val out = FloatArray(192)
        for (i in 0 until 128) out[i] = hog[i] * 0.62f
        for (i in 0 until 36) out[128 + i] = patch[i] * 0.25f
        for (i in 0 until 28) out[164 + i] = geo[i] * 0.13f
        l2Norm(out); return out
    }

    private fun l2Norm(v: FloatArray) { var s = 0f; for (x in v) s += x * x; val n = sqrt(s); if (n > 1e-6f) for (i in v.indices) v[i] /= n }

    fun findBestMatch(query: FloatArray, profiles: Collection<BiometricProfile>, threshold: Float = 0.56f): FaceMatchResult? {
        val effThresh = if (query.size == 144) 0.80f else threshold
        var best: BiometricProfile? = null; var bestS = -1f; var secondS = -1f
        for (p in profiles) {
            var t1 = -1f; var t2 = -1f
            for (v in p.faceVectors) {
                if (v.size != query.size) continue
                var dot = 0f; for (i in query.indices) dot += query[i] * v[i]
                if (dot > t1) { t2 = t1; t1 = dot } else if (dot > t2) t2 = dot
            }
            if (t1 < -0.5f) continue
            val sc = if (t2 > -0.5f) t1 * 0.78f + t2 * 0.22f else t1
            if (sc > bestS) { secondS = bestS; bestS = sc; best = p } else if (sc > secondS) secondS = sc
        }
        val marginOk = secondS < -0.5f || bestS >= 0.72f || (bestS - secondS) >= 0.045f
        return if (best != null && bestS >= effThresh && marginOk) FaceMatchResult(best, bestS) else null
    }
}
