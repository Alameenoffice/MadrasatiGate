package com.madrasati.gate.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class GateAttendanceService(private val store: GateLocalAndHttp) {
    suspend fun recordGateAttendance(cfg: GateConfig, person: GatePerson, methodLabel: String): GateCheckInEvent = withContext(Dispatchers.IO) {
        val sid = store.sanitizeSchoolId(cfg.schoolId)
        val dateIso = store.todayIso(); val timeText = store.nowTimeText(); val nowMs = System.currentTimeMillis()
        val (win, winMsg) = GateDailyLedger.resolveGateWindow(cfg, dateIso)
        if (win == GateWindowState.HOLIDAY) return@withContext GateCheckInEvent("hol_${person.id}_$nowMs", person, "HOLIDAY_BLOCK", winMsg, methodLabel, timeText, dateIso, nowMs, false)
        if (win == GateWindowState.BEFORE_SHIFT || win == GateWindowState.AFTER_SHIFT) return@withContext GateCheckInEvent("out_${person.id}_$nowMs", person, "OUTSIDE_SHIFT", winMsg, methodLabel, timeText, dateIso, nowMs, false)
        var entry = GateDailyLedger.get(store, dateIso, person.id)
        if (entry == null && person.type == PersonType.STAFF) entry = peekStaffCloud(sid, person, dateIso)
        if (entry != null && entry.inCode == "ABSENT") return@withContext GateCheckInEvent("abs_${person.id}_$nowMs", person, "ALREADY_DONE", "تم تسجيل غيابك اليوم لتجاوز مهلة الدوام", methodLabel, timeText, dateIso, nowMs, true)
        if (entry != null && entry.inTime.isNotBlank() && entry.outTime.isNotBlank()) return@withContext GateCheckInEvent("done_${person.id}_$nowMs", person, "ALREADY_DONE", "اكتمل دوامك اليوم (${entry.inTime} - ${entry.outTime})", methodLabel, timeText, dateIso, nowMs, true)
        if (entry != null && entry.inTime.isNotBlank()) {
            if (win != GateWindowState.CHECKOUT_WINDOW) return@withContext GateCheckInEvent("in_${person.id}_$nowMs", person, "ALREADY_IN", "حضورك مسجّل (${entry.inTime}) • الانصراف ${cfg.shiftEnd}", methodLabel, timeText, dateIso, nowMs, true)
            val upd = entry.copy(outTime = timeText, outMs = nowMs)
            val ok = if (person.type == PersonType.STUDENT) pushStudent(sid, person, dateIso, entry.inCode.ifBlank { "PRESENT" }, "حضور ${entry.inTime} • انصراف $timeText ($methodLabel)") else pushStaff(sid, person, dateIso, upd, methodLabel)
            if (!ok) return@withContext GateCheckInEvent("err_${person.id}_$nowMs", person, "OFFLINE_ERROR", "تعذر الحفظ السحابي — تحقق من الاتصال", methodLabel, timeText, dateIso, nowMs, false)
            GateDailyLedger.save(store, dateIso, person.id, upd)
            return@withContext GateCheckInEvent("out_${person.id}_$nowMs", person, "CHECK_OUT", "تم تسجيل الانصراف", methodLabel, timeText, dateIso, nowMs, true)
        }
        if (win == GateWindowState.CHECKOUT_WINDOW) return@withContext GateCheckInEvent("noin_${person.id}_$nowMs", person, "OUTSIDE_SHIFT", "انتهى وقت تسجيل الحضور — البوابة للانصراف فقط", methodLabel, timeText, dateIso, nowMs, false)
        val (code, ar, entryNew) = when (win) {
            GateWindowState.ABSENT_CUTOFF -> Triple("ABSENT", "تم تسجيل غياب لتجاوز مهلة الدوام", DailyGateEntry("", 0L, "ABSENT"))
            GateWindowState.LATE -> Triple("LATE", "دخول متأخر", DailyGateEntry(timeText, nowMs, "LATE"))
            else -> Triple("PRESENT", "تم تسجيل الحضور", DailyGateEntry(timeText, nowMs, "PRESENT"))
        }
        val note = if (code == "ABSENT") "بوابة مدرستي — غياب لتجاوز مهلة الدوام ($methodLabel • $timeText)" else "بوابة مدرستي ($methodLabel • $timeText)"
        val ok = if (person.type == PersonType.STUDENT) pushStudent(sid, person, dateIso, code, note) else pushStaff(sid, person, dateIso, entryNew, methodLabel)
        if (!ok) return@withContext GateCheckInEvent("err_${person.id}_$nowMs", person, "OFFLINE_ERROR", "تعذر الحفظ السحابي — تحقق من الاتصال", methodLabel, timeText, dateIso, nowMs, false)
        GateDailyLedger.save(store, dateIso, person.id, entryNew)
        GateCheckInEvent("in_${person.id}_$nowMs", person, code, ar, methodLabel, timeText, dateIso, nowMs, true)
    }

    private fun peekStaffCloud(sid: String, p: GatePerson, dateIso: String): DailyGateEntry? {
        val safe = p.id.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        val ex = runCatching { JSONObject(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools/$sid/staff_attendance/$dateIso/$safe.json").orEmpty()) }.getOrNull() ?: return null
        val st = ex.optString("status").trim().lowercase()
        val inT = ex.optString("checkInTime").trim()
        if (inT.isEmpty() && st != "absent") return null
        val code = when (st) { "absent" -> "ABSENT"; "late" -> "LATE"; else -> "PRESENT" }
        return DailyGateEntry(inT, ex.optLong("checkInTimestamp"), code, ex.optString("checkOutTime").trim(), ex.optLong("checkOutTimestamp")).also { GateDailyLedger.save(store, dateIso, p.id, it) }
    }

    private fun pushStaff(sid: String, p: GatePerson, dateIso: String, e: DailyGateEntry, method: String): Boolean {
        val safe = p.id.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        val st = when (e.inCode) { "ABSENT" -> "absent"; "LATE" -> "late"; else -> "present" }
        val obj = JSONObject().put("staffId", p.id).put("staffName", p.fullName).put("role", p.roleLabel).put("dateIso", dateIso).put("status", st).put("checkInTime", if (st == "absent") "" else e.inTime).put("checkInTimestamp", if (st == "absent") 0L else e.inMs).put("checkOutTime", e.outTime).put("checkOutTimestamp", e.outMs).put("recordMethod", "electronic_fingerprint_gps").put("distanceMeters", 0).put("adminNotes", if (st == "absent") "بوابة مدرستي — غياب لتجاوز مهلة الدوام ($method)" else "بوابة مدرستي ($method)").put("isManualOverride", false).put("updatedBy", "MadrasatiGate").put("updatedAt", System.currentTimeMillis())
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

    suspend fun flushOfflineQueue(cfg: GateConfig): Int = withContext(Dispatchers.IO) { store.prefs.edit().remove("offline_queue").apply(); 0 }
    fun pendingOfflineCount(): Int = 0
}
