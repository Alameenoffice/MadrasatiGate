package com.madrasati.gate.data

import android.util.Base64
import org.json.JSONArray
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlin.math.sqrt

object BiometricCodec {
    fun encodeQ16(vectors: List<FloatArray>): JSONArray {
        val arr = JSONArray()
        for (vec in vectors) {
            if (vec.isEmpty() || !isValid(vec)) continue
            val buf = ByteBuffer.allocate(vec.size * 2)
            for (x in vec) buf.putShort((x.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
            arr.put(Base64.encodeToString(buf.array(), Base64.NO_WRAP))
        }
        return arr
    }

    fun decodeQ16(arr: JSONArray?): List<FloatArray> {
        if (arr == null) return emptyList()
        val out = mutableListOf<FloatArray>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isEmpty()) continue
            val b = runCatching { Base64.decode(s, Base64.DEFAULT) }.getOrNull() ?: continue
            if (b.size < 4 || b.size % 2 != 0) continue
            val buf = ByteBuffer.wrap(b)
            val f = FloatArray(b.size / 2) { buf.short / 32767f }
            if (normalizeInPlace(f)) out.add(f)
        }
        return out
    }

    fun isValid(v: FloatArray): Boolean {
        var sq = 0f
        for (x in v) { if (!x.isFinite()) return false; sq += x * x }
        return sqrt(sq) > 0.1f
    }

    fun normalizeInPlace(v: FloatArray): Boolean {
        var sq = 0f
        for (x in v) { if (!x.isFinite()) return false; sq += x * x }
        val n = sqrt(sq); if (n < 0.1f) return false
        for (i in v.indices) v[i] /= n
        return true
    }
}
