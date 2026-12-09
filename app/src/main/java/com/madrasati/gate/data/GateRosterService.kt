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
            val sh = fetchSchoolShift(sid)
            store.saveConfig(cur.copy(schoolId = sid, schoolName = schoolName, shiftType = sh?.shiftType ?: cur.shiftType, shiftStart = sh?.shiftStart ?: cur.shiftStart, shiftEnd = sh?.shiftEnd ?: cur.shiftEnd, lateGraceMinutes = sh?.lateGraceMinutes ?: cur.lateGraceMinutes, absenceAfterHours = sh?.absenceAfterHours ?: cur.absenceAfterHours, weekendDaysCsv = sh?.weekendDaysCsv ?: cur.weekendDaysCsv, todayHolidayLabel = sh?.todayHolidayLabel ?: "", todayHolidayDate = sh?.todayHolidayDate ?: ""))
            Result.success(schoolName to fetchRosterInternal(sid))
        }

    suspend fun syncAllFromCloud(schoolId: String): Triple<List<GatePerson>, Map<String, BiometricProfile>, SchoolShiftSync?> =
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
            val shift = fetchSchoolShift(sid)
            Triple(roster, merged, shift)
        }


    fun fetchSchoolShift(schoolId: String): SchoolShiftSync? {
        val sid = GateRegistryResolver.resolve(store, schoolId)?.schoolId ?: store.sanitizeSchoolId(schoolId)
        if (sid.isBlank()) return null
        val today = store.todayIso()
        val raw = store.unwrapPayloadJson(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/school_shift_schedule.json"))
        val o = runCatching { if (raw.isNotBlank() && raw != "null") JSONObject(raw) else null }.getOrNull()
        val rawType = o?.optString("shiftType", "morning")?.trim()?.lowercase().orEmpty()
        val isEv = rawType == "evening" || rawType.contains("مسائ")
        val type = if (isEv) "evening" else "morning"
        val defSt = if (isEv) "13:00" else "08:00"; val defEn = if (isEv) "17:30" else "12:30"
        val st = o?.optString("shiftStart", defSt)?.trim()?.ifBlank { defSt } ?: defSt
        val en = o?.optString("shiftEnd", defEn)?.trim()?.ifBlank { defEn } ?: defEn
        val grace = (o?.optInt("lateGraceMinutes", 15) ?: 15).coerceIn(0, 180)
        val absHrs = (o?.optInt("absenceAfterHours", 2) ?: 2).coerceIn(1, 8)
        val wDays = mutableListOf<Int>()
        o?.optJSONArray("weekendDays")?.let { a -> for (k in 0 until a.length()) a.optInt(k, -1).takeIf { it in 1..7 }?.let { wDays.add(it) } }
        var holidayLabel = ""
        val holRaw = store.unwrapPayloadJson(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/settings/holidays.json"))
        runCatching {
            if (holRaw.isNotBlank() && holRaw != "null") {
                val ho = JSONObject(holRaw)
                ho.optJSONArray("officialHolidays")?.let { arr ->
                    for (k in 0 until arr.length()) {
                        val it = arr.optJSONObject(k) ?: continue
                        val d = normDigits(it.optString("dateIso")).trim()
                        if (d == today) { holidayLabel = it.optString("title", "عطلة رسمية").trim().ifBlank { "عطلة رسمية" }; break }
                    }
                }
                if (ho.has("weeklyDaysOff")) {
                    wDays.clear()
                    ho.optJSONArray("weeklyDaysOff")?.let { arr -> for (k in 0 until arr.length()) arabicDayToCal(arr.optString(k))?.let { wDays.add(it) } }
                }
            }
        }
        val finalCsv = (if (wDays.isEmpty() && holRaw.isBlank()) listOf(6, 7) else wDays.distinct()).joinToString(",")
        return SchoolShiftSync(type, st, en, grace, absHrs, finalCsv, holidayLabel, today)
    }

    private fun normDigits(s: String): String = s.map { c -> when (c) { in '٠'..'٩' -> ('0' + (c - '٠')); in '۰'..'۹' -> ('0' + (c - '۰')); else -> c } }.joinToString("")
    private fun arabicDayToCal(raw: String): Int? = when (raw.trim().replace("أ", "ا").replace("إ", "ا").replace("آ", "ا")) {
        "الاحد", "احد" -> 1; "الاثنين", "اثنين" -> 2; "الثلاثاء", "ثلاثاء" -> 3; "الاربعاء", "اربعاء" -> 4
        "الخميس", "خميس" -> 5; "الجمعة", "جمعة" -> 6; "السبت", "سبت" -> 7; else -> null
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
