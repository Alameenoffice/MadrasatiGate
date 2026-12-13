package com.madrasati.gate.data

import org.json.JSONArray
import org.json.JSONObject

object GateFirebaseConfig {
    const val DATABASE_URL = "https://madrasati-app-d51dd-default-rtdb.firebaseio.com"
    const val FIRESTORE_BASE = "https://firestore.googleapis.com/v1/projects/madrasati-app-d51dd/databases/(default)/documents"
}

enum class PersonType(val arabicLabel: String) { STUDENT("طالب"), STAFF("كادر") }

data class GatePerson(
    val id: String, val fullName: String, val type: PersonType, val roleLabel: String,
    val gradeClass: String = "", val sectionName: String = "", val username: String = ""
)

data class BiometricProfile(
    val personId: String, val personName: String, val personType: PersonType,
    val faceVectors: List<FloatArray> = emptyList(), val hasDeviceFingerprint: Boolean = false,
    val usbTemplateHex: String = "", val updatedAt: Long = System.currentTimeMillis()
) {
    val isNeuralV2: Boolean get() = faceVectors.any { it.size == 512 }

    fun toJson(): JSONObject = JSONObject().apply {
        val valid = faceVectors.filter { BiometricCodec.isValid(it) }
        put("personId", personId); put("personName", personName); put("personType", personType.name)
        put("hasDeviceFingerprint", hasDeviceFingerprint); put("usbTemplateHex", usbTemplateHex)
        put("updatedAt", updatedAt); put("engineVersion", if (valid.any { it.size == 512 }) 2 else 1)
        put("faceVectorsB64", BiometricCodec.encodeQ16(valid))
    }

    companion object {
        fun fromJson(o: JSONObject): BiometricProfile? {
            val id = o.optString("personId").trim()
            if (id.isEmpty()) return null
            val type = runCatching { PersonType.valueOf(o.optString("personType", "STUDENT")) }.getOrDefault(PersonType.STUDENT)
            val vecs = BiometricCodec.decodeQ16(o.optJSONArray("faceVectorsB64")).toMutableList()
            if (vecs.isEmpty()) {
                val arr = o.optJSONArray("faceVectors")
                if (arr != null) for (i in 0 until arr.length()) {
                    val v = arr.optJSONArray(i) ?: continue
                    val f = FloatArray(v.length()) { idx -> v.optDouble(idx, 0.0).toFloat() }
                    if (f.isNotEmpty() && BiometricCodec.normalizeInPlace(f)) vecs.add(f)
                }
            }
            return BiometricProfile(id, o.optString("personName"), type, vecs, o.optBoolean("hasDeviceFingerprint", false), o.optString("usbTemplateHex", ""), o.optLong("updatedAt", 0L))
        }
    }
}

data class GateCheckInEvent(
    val id: String, val person: GatePerson, val statusCode: String, val statusArabic: String,
    val methodLabel: String, val timeText: String, val dateIso: String,
    val timestamp: Long = System.currentTimeMillis(), val syncedToCloud: Boolean = false
)

enum class GateWindowState { HOLIDAY, BEFORE_SHIFT, ON_TIME, LATE, ABSENT_CUTOFF, CHECKOUT_WINDOW, AFTER_SHIFT }

data class GateConfig(
    val schoolId: String = "", val schoolName: String = "", val adminPin: String = "1234",
    val shiftType: String = "morning", val shiftStart: String = "08:00", val shiftEnd: String = "12:30",
    val lateGraceMinutes: Int = 15, val absenceAfterHours: Int = 2,
    val weekendDaysCsv: String = "6,7", val todayHolidayLabel: String = "", val todayHolidayDate: String = ""
) {
    val shiftTypeArabic: String get() = if (shiftType.equals("evening", true)) "مسائي" else "صباحي"
}

data class SchoolShiftSync(
    val shiftType: String, val shiftStart: String, val shiftEnd: String, val lateGraceMinutes: Int,
    val absenceAfterHours: Int = 2, val weekendDaysCsv: String = "6,7",
    val todayHolidayLabel: String = "", val todayHolidayDate: String = ""
)
