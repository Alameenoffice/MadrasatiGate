package com.madrasati.gate.biometric

import android.content.Context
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
            .setMinFaceSize(0.16f).build()
    )

    fun init(context: Context): Boolean = FaceNetEmbedder.ensureLoaded(context)

    fun rotateAndMirrorBitmap(src: Bitmap, rot: Int, isFront: Boolean): Bitmap {
        val m = Matrix()
        if (rot != 0) m.postRotate(rot.toFloat())
        if (isFront) m.postScale(-1f, 1f)
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    fun matchesPose(r: FaceAnalysisResult, step: FacePoseStep): Boolean {
        if (!r.faceDetected || !r.isLiveAndCentered || r.vector == null || r.faceWidthRatio < 0.18f) return false
        return when (step) {
            FacePoseStep.FRONT -> abs(r.screenYaw) <= 11f && abs(r.pitch) <= 13f && abs(r.roll) <= 15f
            FacePoseStep.RIGHT -> r.screenYaw in 11f..42f && abs(r.pitch) <= 24f
            FacePoseStep.LEFT -> r.screenYaw in -42f..-11f && abs(r.pitch) <= 24f
            FacePoseStep.UP -> r.pitch in 9f..36f && abs(r.screenYaw) <= 24f
            FacePoseStep.DOWN -> r.pitch in -36f..-8f && abs(r.screenYaw) <= 24f
        }
    }

    suspend fun analyzeFrame(bitmap: Bitmap, forEnrollment: Boolean = false): FaceAnalysisResult {
        if (!FaceNetEmbedder.isReady) return FaceAnalysisResult(false, false, "جارٍ تهيئة محرك الذكاء الاصطناعي...")
        val faces = detectFaces(bitmap)
        if (faces.isEmpty()) return FaceAnalysisResult(false, false, "قف أمام الكاميرا لتسجيل حضورك")
        val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }!!
        val ratio = face.boundingBox.width().toFloat() / max(1, bitmap.width)
        val lEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
        val rawYaw = face.headEulerAngleY; val pitch = face.headEulerAngleX; val roll = face.headEulerAngleZ
        val screenYaw = if (lEye != null && rEye != null && nose != null) {
            (if (nose.x >= (lEye.x + rEye.x) * 0.5f) 1f else -1f) * abs(rawYaw)
        } else rawYaw
        if (ratio < 0.16f) return FaceAnalysisResult(true, false, "اقترب قليلاً من الكاميرا", screenYaw = screenYaw, pitch = pitch, roll = roll, faceWidthRatio = ratio)
        val maxY = if (forEnrollment) 44f else 34f; val maxP = if (forEnrollment) 38f else 28f; val maxR = if (forEnrollment) 30f else 26f
        if (abs(rawYaw) > maxY || abs(pitch) > maxP || abs(roll) > maxR) {
            return FaceAnalysisResult(true, false, "وجّه وجهك نحو الكاميرا", screenYaw = screenYaw, pitch = pitch, roll = roll, faceWidthRatio = ratio)
        }
        val eyesOpen = ((face.leftEyeOpenProbability ?: 0.85f) + (face.rightEyeOpenProbability ?: 0.85f)) / 2f
        val crop = alignedCrop(bitmap, face, FaceNetEmbedder.inputSize)
            ?: return FaceAnalysisResult(true, false, "اضبط موضع الوجه داخل الدائرة", screenYaw = screenYaw, pitch = pitch, roll = roll, faceWidthRatio = ratio)
        val q = FaceNetEmbedder.checkQuality(crop, strict = forEnrollment)
        if (!q.ok) {
            crop.recycle()
            return FaceAnalysisResult(true, false, q.reason, eyesOpenProb = eyesOpen, screenYaw = screenYaw, pitch = pitch, roll = roll, faceWidthRatio = ratio)
        }
        val vec = FaceNetEmbedder.embedWithMirror(crop)
        crop.recycle()
        if (vec == null) return FaceAnalysisResult(true, false, "اضبط الإضاءة وموضع الوجه", screenYaw = screenYaw, pitch = pitch, roll = roll, faceWidthRatio = ratio)
        return FaceAnalysisResult(true, true, "تم التقاط الملامح بدقة عالية", vec, eyesOpen, screenYaw, pitch, roll, ratio)
    }

    private suspend fun detectFaces(bitmap: Bitmap): List<Face> = suspendCancellableCoroutine { cont ->
        detector.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
            .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
    }

    private fun alignedCrop(src: Bitmap, face: Face, size: Int): Bitmap? {
        val lE = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rE = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (lE != null && rE != null) {
            val e1 = if (lE.x <= rE.x) lE else rE; val e2 = if (lE.x <= rE.x) rE else lE
            val dx = e2.x - e1.x; val dy = e2.y - e1.y; val d = hypot(dx, dy)
            if (d >= 16f) {
                val ang = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                val cosYaw = cos(Math.toRadians(abs(face.headEulerAngleY).coerceAtMost(42f).toDouble())).toFloat().coerceAtLeast(0.74f)
                val dEff = max(d / cosYaw, face.boundingBox.width() * 0.35f)
                val sc = (size * 0.38f) / dEff
                val m = Matrix().apply {
                    postTranslate(-(e1.x + e2.x) * 0.5f, -(e1.y + e2.y) * 0.5f)
                    postRotate(-ang); postScale(sc, sc); postTranslate(size * 0.5f, size * 0.37f)
                }
                Canvas(out).drawBitmap(src, m, paint)
                return out
            }
        }
        val b = face.boundingBox; val padX = (b.width() * 0.12f).toInt(); val padY = (b.height() * 0.14f).toInt()
        val l = max(0, b.left - padX); val t = max(0, b.top - padY)
        val r = min(src.width, b.right + padX); val bt = min(src.height, b.bottom + padY)
        if (r - l < 32 || bt - t < 32) { out.recycle(); return null }
        Canvas(out).drawBitmap(src, Rect(l, t, r, bt), Rect(0, 0, size, size), paint)
        return out
    }

    fun buildEnrolledTemplates(samples: List<FloatArray>): List<FloatArray> {
        val valid = samples.filter { it.size == FaceNetEmbedder.embeddingDim }
        if (valid.size <= 1) return valid
        val centroid = averageNorm(valid) ?: return valid
        return listOf(centroid) + valid.take(6)
    }

    fun adaptProfileIfNeeded(profile: BiometricProfile, query: FloatArray, similarity: Float): BiometricProfile? {
        if (query.size != 512 || !profile.isNeuralV2 || similarity < 0.72f) return null
        if (System.currentTimeMillis() - profile.updatedAt < 12L * 3600L * 1000L) return null
        val vecs = profile.faceVectors.filter { it.size == 512 }
        if (vecs.isEmpty()) return null
        var maxDot = -1f
        for (v in vecs) { val d = dot(query, v); if (d > maxDot) maxDot = d }
        if (maxDot > 0.91f) return null
        val base = if (vecs.size > 1) vecs.drop(1) else vecs
        val updatedBase = (base + listOf(query.copyOf())).takeLast(7)
        val centroid = averageNorm(updatedBase) ?: return null
        return profile.copy(faceVectors = listOf(centroid) + updatedBase, updatedAt = System.currentTimeMillis())
    }

    fun findBestMatch(query: FloatArray, profiles: Collection<BiometricProfile>, threshold: Float = 0.58f): FaceMatchResult? {
        val isNeural = query.size == 512
        val effThresh = if (isNeural) threshold else 0.70f
        var best: BiometricProfile? = null; var bestS = -1f; var secondS = -1f
        for (p in profiles) {
            val vecs = p.faceVectors.filter { it.size == query.size }
            if (vecs.isEmpty()) continue
            var t1 = -1f; var t2 = -1f
            for (v in vecs) {
                val d = dot(query, v)
                if (d > t1) { t2 = t1; t1 = d } else if (d > t2) t2 = d
            }
            val sc = if (isNeural && vecs.size >= 3) {
                val cDot = dot(query, vecs[0])
                t1 * 0.65f + t2 * 0.20f + cDot * 0.15f
            } else if (t2 > -0.5f) t1 * 0.78f + t2 * 0.22f else t1
            if (sc > bestS) { secondS = bestS; bestS = sc; best = p } else if (sc > secondS) secondS = sc
        }
        val marginOk = secondS < -0.5f || bestS >= 0.74f || (bestS - secondS) >= 0.06f
        return if (best != null && bestS >= effThresh && marginOk) FaceMatchResult(best, bestS) else null
    }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var s = 0f; for (i in a.indices) s += a[i] * b[i]; return s
    }

    private fun averageNorm(list: List<FloatArray>): FloatArray? {
        val dim = list.firstOrNull()?.size ?: return null
        val avg = FloatArray(dim)
        for (v in list) for (i in 0 until dim) avg[i] += v[i]
        var sq = 0f; for (x in avg) sq += x * x
        val n = sqrt(sq); if (n < 1e-6f) return null
        for (i in avg.indices) avg[i] /= n
        return avg
    }
}
