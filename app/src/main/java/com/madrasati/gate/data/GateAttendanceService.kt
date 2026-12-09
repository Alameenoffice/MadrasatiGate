package com.madrasati.gate.data
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class GateAttendanceService(private val store: GateLocalAndHttp) {
    suspend fun recordGateAttendance(cfg: GateConfig, person: GatePerson, methodLabel: String): GateCheckInEvent = withContext(Dispatchers.IO) {
        val sid = store.sanitizeSchoolId(cfg.schoolId)
        val dateIso = store.todayIso(); val timeText = store.nowTimeText(); val nowMs = System.currentTimeMillis()
        var entry = GateDailyLedger.get(store, dateIso, person.id)
        if (entry == null && person.type == PersonType.STAFF) entry = peekStaffCloud(sid, person, dateIso)
        if (entry != null && entry.inTime.isNotBlank() && entry.outTime.isNotBlank()) {
            return@withContext GateCheckInEvent("done_${person.id}_$nowMs", person, "ALREADY_DONE", "اكتمل دوامك (${entry.inTime} - ${entry.outTime})", methodLabel, timeText, dateIso, nowMs, true)
        }
        if (entry != null && entry.inTime.isNotBlank()) {
            if (!GateDailyLedger.isCheckoutOpen(cfg)) {
                return@withContext GateCheckInEvent("in_${person.id}_$nowMs", person, "ALREADY_IN", "حضورك مسجّل (${entry.inTime}) • الانصراف ${cfg.shiftEnd}", methodLabel, timeText, dateIso, nowMs, true)
            }
            val upd = entry.copy(outTime = timeText, outMs = nowMs)
            GateDailyLedger.save(store, dateIso, person.id, upd)
            val ok = if (person.type == PersonType.STUDENT) pushStudent(sid, person, dateIso, entry.inCode.ifBlank { "PRESENT" }, "حضور ${entry.inTime} • انصراف $timeText ($methodLabel)")
            else pushStaff(sid, person, dateIso, upd, methodLabel)
            if (!ok) enqueueOffline(person, "CHECK_OUT", methodLabel, dateIso, timeText, nowMs)
            return@withContext GateCheckInEvent("out_${person.id}_$nowMs", person, "CHECK_OUT", "انصراف ✓", methodLabel, timeText, dateIso, nowMs, ok)
        }
        val late = store.isLateNow(cfg); val code = if (late) "LATE" else "PRESENT"; val ar = if (late) "دخول متأخر" else "حضور ✓"
        val created = DailyGateEntry(timeText, nowMs, code)
        GateDailyLedger.save(store, dateIso, person.id, created)
        val ok = if (person.type == PersonType.STUDENT) pushStudent(sid, person, dateIso, code, "بوابة مدرستي ($methodLabel • $timeText)")
        else pushStaff(sid, person, dateIso, created, methodLabel)
        if (!ok) enqueueOffline(person, code, methodLabel, dateIso, timeText, nowMs)
        GateCheckInEvent("in_${person.id}_$nowMs", person, code, ar, methodLabel, timeText, dateIso, nowMs, ok)
    }
    private fun peekStaffCloud(sid: String, p: GatePerson, dateIso: String): DailyGateEntry? {
        val safe = p.id.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        val ex = runCatching { JSONObject(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/staff_attendance/$dateIso/$safe.json").orEmpty()) }.getOrNull() ?: return null
        val inT = ex.optString("checkInTime").trim(); if (inT.isEmpty()) return null
        return DailyGateEntry(inT, ex.optLong("checkInTimestamp"), if (ex.optString("status") == "late") "LATE" else "PRESENT", ex.optString("checkOutTime").trim(), ex.optLong("checkOutTimestamp")).also { GateDailyLedger.save(store, dateIso, p.id, it) }
    }
    private fun pushStaff(sid: String, p: GatePerson, dateIso: String, e: DailyGateEntry, method: String): Boolean {
        val safe = p.id.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        val obj = JSONObject().put("staffId", p.id).put("staffName", p.fullName).put("role", p.roleLabel).put("dateIso", dateIso).put("status", if (e.inCode == "LATE") "late" else "present").put("checkInTime", e.inTime).put("checkInTimestamp", e.inMs).put("checkOutTime", e.outTime).put("checkOutTimestamp", e.outMs).put("recordMethod", "electronic_fingerprint_gps").put("distanceMeters", 0).put("adminNotes", "بوابة مدرستي ($method)").put("isManualOverride", false).put("updatedBy", "MadrasatiGate").put("updatedAt", System.currentTimeMillis())
        return store.httpWrite("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/staff_attendance/$dateIso/$safe.json", "PUT", obj.toString())
    }
    private fun pushStudent(sid: String, p: GatePerson, dateIso: String, code: String, note: String): Boolean {
        val url = "${GateFirebaseConfig.DATABASE_URL}/schools/$sid/attendance.json"; val arr = JSONArray()
        arr.put(JSONObject().put("id", "attendance_${dateIso}_${p.id}").put("studentId", p.id).put("studentName", p.fullName).put("gradeClass", p.gradeClass).put("sectionName", p.sectionName).put("date", dateIso).put("status", code).put("note", note).put("schoolId", sid))
        runCatching { val old = JSONArray(store.unwrapPayloadJson(store.httpGet(url))); for (i in 0 until old.length()) { val o = old.optJSONObject(i) ?: continue; if (o.optString("studentId") != p.id || o.optString("date") != dateIso) arr.put(o) } }
        val payload = arr.toString()
        val okR = store.httpWrite(url, "PUT", JSONObject().put("payloadJson", payload).put("updatedAt", System.currentTimeMillis()).toString())
        val okF = store.httpWrite("${GateFirebaseConfig.FIRESTORE_BASE}/schools/$sid/attendance/state", "PATCH", JSONObject().put("fields", JSONObject().put("payloadJson", JSONObject().put("stringValue", payload))).toString())
        return okR || okF
    }
    private fun enqueueOffline(p: GatePerson, code: String, method: String, dateIso: String, timeText: String, ts: Long) {
        val arr = runCatching { JSONArray(store.prefs.getString("offline_queue", "[]")) }.getOrDefault(JSONArray())
        arr.put(JSONObject().put("id", p.id).put("fullName", p.fullName).put("type", p.type.name).put("roleLabel", p.roleLabel).put("gradeClass", p.gradeClass).put("sectionName", p.sectionName).put("statusCode", code).put("methodLabel", method).put("dateIso", dateIso).put("timeText", timeText).put("ts", ts))
        store.prefs.edit().putString("offline_queue", arr.toString()).apply()
    }
    suspend fun flushOfflineQueue(cfg: GateConfig): Int = withContext(Dispatchers.IO) {
        val sid = store.sanitizeSchoolId(cfg.schoolId); if (sid.isBlank()) return@withContext 0
        val arr = runCatching { JSONArray(store.prefs.getString("offline_queue", "[]")) }.getOrDefault(JSONArray()); if (arr.length() == 0) return@withContext 0
        val rem = JSONArray(); var flushed = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val p = GatePerson(o.optString("id"), o.optString("fullName"), runCatching { PersonType.valueOf(o.optString("type")) }.getOrDefault(PersonType.STUDENT), o.optString("roleLabel"), o.optString("gradeClass"), o.optString("sectionName"))
            val d = o.optString("dateIso", store.todayIso()); val t = o.optString("timeText", store.nowTimeText()); val m = o.optString("methodLabel", "بصمة"); val c = o.optString("statusCode", "PRESENT")
            val ok = if (p.type == PersonType.STUDENT) pushStudent(sid, p, d, if (c == "CHECK_OUT") "PRESENT" else c, "بوابة مدرستي ($m • $t)")
            else pushStaff(sid, p, d, GateDailyLedger.get(store, d, p.id) ?: DailyGateEntry(t, o.optLong("ts"), c), m)
            if (ok) flushed++ else rem.put(o)
        }
        store.prefs.edit().putString("offline_queue", rem.toString()).apply(); flushed
    }
    fun pendingOfflineCount(): Int = runCatching { JSONArray(store.prefs.getString("offline_queue", "[]")).length() }.getOrDefault(0)
}
