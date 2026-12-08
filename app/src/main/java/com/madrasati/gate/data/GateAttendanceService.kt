package com.madrasati.gate.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class GateAttendanceService(private val store: GateLocalAndHttp) {

    suspend fun recordGateAttendance(cfg: GateConfig, person: GatePerson, methodLabel: String): GateCheckInEvent =
        withContext(Dispatchers.IO) {
            val sid = store.sanitizeSchoolId(cfg.schoolId)
            val dateIso = store.todayIso(); val timeText = store.nowTimeText(); val nowMs = System.currentTimeMillis()
            val late = store.isLateNow(cfg)
            if (person.type == PersonType.STUDENT) {
                val code = if (late) "LATE" else "PRESENT"; val ar = if (late) "متأخر" else "حاضر"
                val ok = pushStudent(sid, person, dateIso, code, "بوابة مدرستي ($methodLabel • $timeText)")
                if (!ok) enqueueOffline(person, code, methodLabel, dateIso, timeText, nowMs)
                GateCheckInEvent("stu_${person.id}_$nowMs", person, code, ar, methodLabel, timeText, dateIso, nowMs, ok)
            } else {
                val (code, ar, ok) = pushStaff(sid, person, dateIso, timeText, nowMs, late, methodLabel)
                if (!ok) enqueueOffline(person, code, methodLabel, dateIso, timeText, nowMs)
                GateCheckInEvent("stf_${person.id}_$nowMs", person, code, ar, methodLabel, timeText, dateIso, nowMs, ok)
            }
        }

    private fun pushStudent(sid: String, p: GatePerson, dateIso: String, code: String, note: String): Boolean {
        val rtdbUrl = "${GateFirebaseConfig.DATABASE_URL}/schools/$sid/attendance.json"
        val existingRaw = store.unwrapPayloadJson(store.httpGet(rtdbUrl))
        val arr = JSONArray()
        arr.put(JSONObject().apply {
            put("id", "attendance_${dateIso}_${p.id}"); put("studentId", p.id); put("studentName", p.fullName)
            put("gradeClass", p.gradeClass); put("sectionName", p.sectionName)
            put("date", dateIso); put("status", code); put("note", note); put("schoolId", sid)
        })
        runCatching {
            val old = JSONArray(existingRaw)
            for (i in 0 until old.length()) {
                val o = old.optJSONObject(i) ?: continue
                if (o.optString("studentId") == p.id && o.optString("date") == dateIso) continue
                arr.put(o)
            }
        }
        val payload = arr.toString()
        val okRtdb = store.httpWrite(rtdbUrl, "PUT", JSONObject().put("payloadJson", payload).put("updatedAt", System.currentTimeMillis()).toString())
        val fsBody = JSONObject().put("fields", JSONObject().put("payloadJson", JSONObject().put("stringValue", payload))).toString()
        val okFs = store.httpWrite("${GateFirebaseConfig.FIRESTORE_BASE}/schools/$sid/attendance/state", "PATCH", fsBody)
        return okRtdb || okFs
    }

    private fun pushStaff(sid: String, p: GatePerson, dateIso: String, timeText: String, nowMs: Long, late: Boolean, method: String): Triple<String, String, Boolean> {
        val safeId = p.id.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        val url = "${GateFirebaseConfig.DATABASE_URL}/schools/$sid/staff_attendance/$dateIso/$safeId.json"
        val ex = runCatching { JSONObject(store.httpGet(url).orEmpty()) }.getOrNull()
        val checkedIn = ex != null && (ex.optString("checkInTime").isNotBlank() || ex.optLong("checkInTimestamp", 0L) > 0L)
        val code: String; val ar: String
        val obj = JSONObject().apply {
            put("staffId", p.id); put("staffName", p.fullName); put("role", p.roleLabel); put("dateIso", dateIso)
            if (checkedIn) {
                code = "CHECK_OUT"; ar = "انصراف"
                put("status", ex!!.optString("status", "present")); put("checkInTime", ex.optString("checkInTime"))
                put("checkInTimestamp", ex.optLong("checkInTimestamp", 0L)); put("checkOutTime", timeText); put("checkOutTimestamp", nowMs)
            } else {
                code = if (late) "LATE" else "PRESENT"; ar = if (late) "دخول متأخر" else "حضور"
                put("status", if (late) "late" else "present"); put("checkInTime", timeText); put("checkInTimestamp", nowMs)
                put("checkOutTime", ""); put("checkOutTimestamp", 0L)
            }
            put("recordMethod", "electronic_fingerprint_gps"); put("distanceMeters", 0)
            put("adminNotes", "بوابة مدرستي ($method)"); put("isManualOverride", false)
            put("updatedBy", "MadrasatiGate"); put("updatedAt", nowMs)
        }
        return Triple(code, ar, store.httpWrite(url, "PUT", obj.toString()))
    }

    private fun enqueueOffline(p: GatePerson, code: String, method: String, dateIso: String, timeText: String, ts: Long) {
        val arr = runCatching { JSONArray(store.prefs.getString("offline_queue", "[]")) }.getOrDefault(JSONArray())
        arr.put(JSONObject().apply {
            put("id", p.id); put("fullName", p.fullName); put("type", p.type.name); put("roleLabel", p.roleLabel)
            put("gradeClass", p.gradeClass); put("sectionName", p.sectionName); put("statusCode", code)
            put("methodLabel", method); put("dateIso", dateIso); put("timeText", timeText); put("ts", ts)
        })
        store.prefs.edit().putString("offline_queue", arr.toString()).apply()
    }

    suspend fun flushOfflineQueue(cfg: GateConfig): Int = withContext(Dispatchers.IO) {
        val sid = store.sanitizeSchoolId(cfg.schoolId)
        if (sid.isBlank()) return@withContext 0
        val arr = runCatching { JSONArray(store.prefs.getString("offline_queue", "[]")) }.getOrDefault(JSONArray())
        if (arr.length() == 0) return@withContext 0
        val rem = JSONArray(); var flushed = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val p = GatePerson(o.optString("id"), o.optString("fullName"), runCatching { PersonType.valueOf(o.optString("type")) }.getOrDefault(PersonType.STUDENT), o.optString("roleLabel"), o.optString("gradeClass"), o.optString("sectionName"))
            val d = o.optString("dateIso", store.todayIso()); val t = o.optString("timeText", store.nowTimeText()); val m = o.optString("methodLabel", "بصمة")
            val ok = if (p.type == PersonType.STUDENT) pushStudent(sid, p, d, o.optString("statusCode", "PRESENT"), "بوابة مدرستي ($m • $t)")
            else pushStaff(sid, p, d, t, o.optLong("ts", System.currentTimeMillis()), o.optString("statusCode") == "LATE", m).third
            if (ok) flushed++ else rem.put(o)
        }
        store.prefs.edit().putString("offline_queue", rem.toString()).apply()
        flushed
    }

    fun pendingOfflineCount(): Int = runCatching { JSONArray(store.prefs.getString("offline_queue", "[]")).length() }.getOrDefault(0)
}

class GateCloudRepository(context: Context) {
    val store = GateLocalAndHttp(context)
    val rosterService = GateRosterService(store)
    val attendanceService = GateAttendanceService(store)
}
