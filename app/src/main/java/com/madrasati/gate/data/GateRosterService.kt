package com.madrasati.gate.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class GateRosterService(private val store: GateLocalAndHttp) {
    @Volatile var lastCloudSyncOk: Boolean = true

    suspend fun verifyAdminAndFetchSchool(schoolInput: String, adminUser: String, adminPass: String): Result<Pair<String, List<GatePerson>>> =
        withContext(Dispatchers.IO) {
            val rawInput = schoolInput.trim()
            if (rawInput.isBlank()) return@withContext Result.failure(IllegalArgumentException("أدخل رمز تفعيل المدرسة أولاً"))

            val resolved = GateRegistryResolver.resolve(store, rawInput)
            val sid = resolved?.schoolId?.takeIf { it.isNotBlank() } ?: store.sanitizeSchoolId(rawInput)
            val passHash = GateRegistryResolver.sha256(adminPass.trim())
            var verified = false

            if (resolved != null && resolved.adminUsername.equals(adminUser.trim(), true)) {
                if (adminPass.trim() == resolved.adminPasswordPlain || passHash.equals(resolved.adminPasswordHash, true)) verified = true
            }

            val usersHttp = store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/users.json")
            if (!verified && !usersHttp.isNullOrBlank() && usersHttp.trim() != "null") {
                for (o in parseUsersObjects(usersHttp)) {
                    val role = o.optString("role").uppercase()
                    val u = o.optString("username").trim()
                    val p = o.optString("password").trim()
                    val ph = o.optString("passwordHash").trim()
                    if (u.equals(adminUser.trim(), true) && (p == adminPass.trim() || ph.equals(passHash, true)) &&
                        role in setOf("ADMIN", "PRINCIPAL", "MANAGER", "SUPERVISOR", "DEVELOPER", "TEACHER")
                    ) { verified = true; break }
                }
            }

            if (resolved == null && (usersHttp.isNullOrBlank() || usersHttp.trim() == "null")) {
                return@withContext Result.failure(IllegalStateException("تعذر العثور على المدرسة ($rawInput) أو لا يوجد إنترنت"))
            }
            if (!verified) return@withContext Result.failure(SecurityException("بيانات حساب الإدارة غير صحيحة لهذه المدرسة"))

            val settingsRaw = store.unwrapPayloadJson(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/settings.json"))
            val schoolName = resolved?.schoolName?.takeIf { it.isNotBlank() }
                ?: runCatching { JSONObject(settingsRaw).optString("schoolName").ifBlank { sid } }.getOrDefault(sid)

            val cur = store.loadConfig()
            store.saveConfig(cur.copy(schoolId = sid, schoolName = schoolName))
            Result.success(schoolName to fetchRosterInternal(sid))
        }

    suspend fun syncAllFromCloud(schoolId: String): Triple<List<GatePerson>, Map<String, BiometricProfile>, Pair<String, String>?> =
        withContext(Dispatchers.IO) {
            val sid = GateRegistryResolver.resolve(store, schoolId)?.schoolId ?: store.sanitizeSchoolId(schoolId)
            val roster = fetchRosterInternal(sid)
            val merged = store.loadCachedProfiles().toMutableMap()
            val cloudTimes = mutableMapOf<String, Long>()
            val mapRaw = store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/gate_biometric_profiles_map.json").orEmpty()
            runCatching { val o = JSONObject(mapRaw); val ks = o.keys(); while (ks.hasNext()) { BiometricProfile.fromJson(o.optJSONObject(ks.next()) ?: continue)?.let { p -> cloudTimes[p.personId] = maxOf(cloudTimes[p.personId] ?: 0L, p.updatedAt); if (merged[p.personId] == null || p.updatedAt >= merged[p.personId]!!.updatedAt) merged[p.personId] = p } } }
            val profRaw = store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/gate_biometric_profiles.json").orEmpty()
            store.parseProfilesJson(profRaw).forEach { (k, v) -> cloudTimes[k] = maxOf(cloudTimes[k] ?: 0L, v.updatedAt); if (merged[k] == null || v.updatedAt >= merged[k]!!.updatedAt) merged[k] = v }
            merged.values.forEach { p -> if (p.updatedAt > (cloudTimes[p.personId] ?: 0L)) store.httpWrite("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/gate_biometric_profiles_map/${store.sanitizeSchoolId(p.personId)}.json", "PUT", p.toJson().toString()) }
            store.saveCachedProfiles(merged)
            val shiftRaw = store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/school_shift_schedule.json").orEmpty()
            val shift = runCatching {
                val o = JSONObject(shiftRaw); val st = o.optString("shiftStart", "")
                if (st.isNotBlank()) st to o.optString("shiftEnd", "13:00").ifBlank { "13:00" } else null
            }.getOrNull()
            Triple(roster, merged, shift)
        }

    private fun parseUsersObjects(rawHttp: String): List<JSONObject> {
        val list = mutableListOf<JSONObject>()
        val unwrapped = store.unwrapPayloadJson(rawHttp)
        runCatching { val arr = JSONArray(unwrapped); for (i in 0 until arr.length()) arr.optJSONObject(i)?.let(list::add) }
        if (list.isEmpty()) {
            runCatching { val obj = JSONObject(rawHttp); val ks = obj.keys(); while (ks.hasNext()) obj.optJSONObject(ks.next())?.let(list::add) }
        }
        return list
    }

    fun fetchRosterInternal(sid: String): List<GatePerson> {
        val people = mutableListOf<GatePerson>()
        val usersHttp = store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/users.json").orEmpty()
        for (o in parseUsersObjects(usersHttp)) {
            if (!o.optBoolean("isActive", true)) continue
            val role = o.optString("role").uppercase()
            if (role in setOf("TEACHER", "ADMIN", "PRINCIPAL", "SUPERVISOR", "STAFF", "COUNSELOR")) {
                val ar = when (role) { "ADMIN", "PRINCIPAL" -> "مدير"; "SUPERVISOR" -> "معاون"; else -> "معلم" }
                val id = o.optString("id").ifBlank { o.optString("userId").ifBlank { o.optString("username") } }
                people.add(GatePerson(id, o.optString("fullName").ifBlank { o.optString("username") }, PersonType.STAFF, ar, username = o.optString("username")))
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
            val sid = GateRegistryResolver.resolve(store, schoolId)?.schoolId ?: store.sanitizeSchoolId(schoolId)
            if (sid.isNotBlank()) {
                val pNew = map[profile.personId]!!
                val ok1 = store.httpWrite("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/gate_biometric_profiles_map/${store.sanitizeSchoolId(pNew.personId)}.json", "PUT", pNew.toJson().toString())
                val arr = JSONArray(); map.values.forEach { arr.put(it.toJson()) }
                val body = JSONObject().put("payloadJson", arr.toString()).put("updatedAt", System.currentTimeMillis()).toString()
                val ok2 = store.httpWrite("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/gate_biometric_profiles.json", "PUT", body)
                lastCloudSyncOk = ok1 || ok2
            }
            map
        }
}
