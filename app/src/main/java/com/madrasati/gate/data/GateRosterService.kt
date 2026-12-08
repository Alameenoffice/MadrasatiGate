package com.madrasati.gate.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class GateRosterService(private val store: GateLocalAndHttp) {

    suspend fun verifyAdminAndFetchSchool(schoolId: String, adminUser: String, adminPass: String): Result<Pair<String, List<GatePerson>>> =
        withContext(Dispatchers.IO) {
            val sid = store.sanitizeSchoolId(schoolId)
            if (sid.isBlank()) return@withContext Result.failure(IllegalArgumentException("أدخل كود المدرسة أولاً"))
            val usersRaw = store.unwrapPayloadJson(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/users.json"))
            if (usersRaw.isBlank()) return@withContext Result.failure(IllegalStateException("تعذر العثور على المدرسة ($sid) أو لا يوجد إنترنت"))
            val usersArr = runCatching { JSONArray(usersRaw) }.getOrNull()
                ?: return@withContext Result.failure(IllegalStateException("صيغة حسابات المدرسة غير صالحة"))

            var ok = false
            for (i in 0 until usersArr.length()) {
                val o = usersArr.optJSONObject(i) ?: continue
                val role = o.optString("role").uppercase()
                if (o.optString("username").trim().equals(adminUser.trim(), true) &&
                    o.optString("password").trim() == adminPass.trim() &&
                    role in setOf("ADMIN", "PRINCIPAL", "MANAGER", "SUPERVISOR", "DEVELOPER", "TEACHER")
                ) { ok = true; break }
            }
            if (!ok) return@withContext Result.failure(SecurityException("بيانات حساب الإدارة غير صحيحة لهذه المدرسة"))

            val settingsRaw = store.unwrapPayloadJson(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/settings.json"))
            val schoolName = runCatching { JSONObject(settingsRaw).optString("schoolName").ifBlank { sid } }.getOrDefault(sid)
            Result.success(schoolName to fetchRosterInternal(sid))
        }

    suspend fun syncAllFromCloud(schoolId: String): Triple<List<GatePerson>, Map<String, BiometricProfile>, Pair<String, String>?> =
        withContext(Dispatchers.IO) {
            val sid = store.sanitizeSchoolId(schoolId)
            val roster = fetchRosterInternal(sid)
            val profRaw = store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/gate_biometric_profiles.json").orEmpty()
            val merged = store.loadCachedProfiles().toMutableMap()
            store.parseProfilesJson(profRaw).forEach { (k, v) -> if (merged[k] == null || v.updatedAt >= merged[k]!!.updatedAt) merged[k] = v }
            store.saveCachedProfiles(merged)
            val shiftRaw = store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/school_shift_schedule.json").orEmpty()
            val shift = runCatching {
                val o = JSONObject(shiftRaw)
                val st = o.optString("shiftStart", "")
                if (st.isNotBlank()) st to o.optString("shiftEnd", "13:00").ifBlank { "13:00" } else null
            }.getOrNull()
            Triple(roster, merged, shift)
        }

    fun fetchRosterInternal(sid: String): List<GatePerson> {
        val people = mutableListOf<GatePerson>()
        val usersRaw = store.unwrapPayloadJson(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/users.json"))
        runCatching {
            val arr = JSONArray(usersRaw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (!o.optBoolean("isActive", true)) continue
                val role = o.optString("role").uppercase()
                if (role in setOf("TEACHER", "ADMIN", "PRINCIPAL", "SUPERVISOR", "STAFF", "COUNSELOR")) {
                    val ar = when (role) { "ADMIN", "PRINCIPAL" -> "مدير"; "SUPERVISOR" -> "معاون"; else -> "معلم" }
                    people.add(GatePerson(o.optString("id"), o.optString("fullName").ifBlank { o.optString("username") }, PersonType.STAFF, ar, username = o.optString("username")))
                }
            }
        }
        val stuRaw = store.unwrapPayloadJson(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/honor_roll.json"))
        runCatching {
            val arr = JSONArray(stuRaw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (!o.optBoolean("isActive", true)) continue
                val id = o.optString("id").trim(); val name = o.optString("studentName").trim()
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    people.add(GatePerson(id, name, PersonType.STUDENT, "طالب", o.optString("gradeClass"), o.optString("sectionName"), o.optString("studentUsername")))
                }
            }
        }
        if (people.isNotEmpty()) store.saveCachedRoster(people)
        return if (people.isNotEmpty()) people else store.loadCachedRoster()
    }

    suspend fun saveBiometricProfile(schoolId: String, profile: BiometricProfile): Map<String, BiometricProfile> =
        withContext(Dispatchers.IO) {
            val map = store.loadCachedProfiles().toMutableMap()
            map[profile.personId] = profile.copy(updatedAt = System.currentTimeMillis())
            store.saveCachedProfiles(map)
            val sid = store.sanitizeSchoolId(schoolId)
            if (sid.isNotBlank()) {
                val arr = JSONArray(); map.values.forEach { arr.put(it.toJson()) }
                val body = JSONObject().put("payloadJson", arr.toString()).put("updatedAt", System.currentTimeMillis()).toString()
                store.httpWrite("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/gate_biometric_profiles.json", "PUT", body)
            }
            map
        }
}
