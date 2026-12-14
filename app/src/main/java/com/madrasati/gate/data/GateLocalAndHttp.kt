package com.madrasati.gate.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class GateLocalAndHttp(context: Context) {
    val prefs = context.getSharedPreferences("madrasati_gate_store_v1", Context.MODE_PRIVATE)

    fun loadConfig(): GateConfig = GateConfig(
        schoolId = prefs.getString("school_id", "") ?: "",
        schoolName = prefs.getString("school_name", "") ?: "",
        adminPin = prefs.getString("admin_pin", "1234") ?: "1234",
        shiftType = prefs.getString("shift_type", "morning") ?: "morning",
        shiftStart = prefs.getString("shift_start", "08:00") ?: "08:00",
        shiftEnd = prefs.getString("shift_end", "13:00") ?: "13:00",
        lateGraceMinutes = prefs.getInt("late_grace", 15),
        absenceAfterHours = prefs.getInt("absence_after_hours", 2),
        weekendDaysCsv = prefs.getString("weekend_days_csv", "6,7") ?: "6,7",
        todayHolidayLabel = prefs.getString("today_holiday_label", "") ?: "",
        todayHolidayDate = prefs.getString("today_holiday_date", "") ?: ""
    )

    fun saveConfig(cfg: GateConfig) {
        prefs.edit().putString("school_id", cfg.schoolId.trim()).putString("school_name", cfg.schoolName.trim())
            .putString("admin_pin", cfg.adminPin.trim().ifBlank { "1234" }).putString("shift_type", cfg.shiftType.ifBlank { "morning" }).putString("shift_start", cfg.shiftStart)
            .putString("shift_end", cfg.shiftEnd).putInt("late_grace", cfg.lateGraceMinutes).putInt("absence_after_hours", cfg.absenceAfterHours).putString("weekend_days_csv", cfg.weekendDaysCsv).putString("today_holiday_label", cfg.todayHolidayLabel).putString("today_holiday_date", cfg.todayHolidayDate).apply()
    }

    private val profilesFile = java.io.File(context.filesDir, "gate_biometric_profiles_v2.json")
    private val profilesLock = Any()

    fun loadCachedProfiles(): Map<String, BiometricProfile> = synchronized(profilesLock) {
        val txt = if (profilesFile.exists()) runCatching { profilesFile.readText(Charsets.UTF_8) }.getOrDefault("") else ""
        if (txt.isNotBlank()) parseProfilesJson(txt)
        else parseProfilesJson(prefs.getString("biometric_profiles", null).orEmpty())
    }

    fun saveCachedProfiles(profiles: Map<String, BiometricProfile>) = synchronized(profilesLock) {
        val arr = JSONArray(); profiles.values.forEach { arr.put(it.toJson()) }
        val json = arr.toString()
        val tmp = java.io.File(profilesFile.parentFile, "gate_biometric_profiles_v2.tmp")
        val ok = runCatching { tmp.writeText(json, Charsets.UTF_8); if (!tmp.renameTo(profilesFile)) profilesFile.writeText(json, Charsets.UTF_8); true }.getOrDefault(false)
        if (ok) prefs.edit().remove("biometric_profiles").apply() else prefs.edit().putString("biometric_profiles", json).apply()
    }

    fun parseProfilesJson(raw: String): Map<String, BiometricProfile> {
        val map = linkedMapOf<String, BiometricProfile>()
        val t = raw.trim()
        if (t.isEmpty() || t == "null") return map
        runCatching {
            val arr = if (t.startsWith("[")) JSONArray(t) else JSONObject(t).optString("payloadJson").takeIf { it.isNotBlank() }?.let { JSONArray(it) } ?: JSONArray()
            for (i in 0 until arr.length()) {
                val p = BiometricProfile.fromJson(arr.optJSONObject(i) ?: continue) ?: continue
                map[p.personId] = p
            }
        }
        return map
    }

    fun saveCachedRoster(list: List<GatePerson>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id); put("fullName", p.fullName); put("type", p.type.name)
                put("roleLabel", p.roleLabel); put("gradeClass", p.gradeClass); put("sectionName", p.sectionName); put("username", p.username)
            })
        }
        prefs.edit().putString("cached_roster", arr.toString()).apply()
    }

    fun loadCachedRoster(): List<GatePerson> {
        val raw = prefs.getString("cached_roster", null) ?: return emptyList()
        val out = mutableListOf<GatePerson>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(GatePerson(o.optString("id"), o.optString("fullName"), runCatching { PersonType.valueOf(o.optString("type")) }.getOrDefault(PersonType.STUDENT), o.optString("roleLabel"), o.optString("gradeClass"), o.optString("sectionName"), o.optString("username")))
            }
        }
        return out
    }

    fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    fun nowTimeText(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())
    fun sanitizeSchoolId(raw: String): String = raw.trim().replace(Regex("[^A-Za-z0-9_\\-]"), "_")

    fun isLateNow(cfg: GateConfig): Boolean {
        val parts = cfg.shiftStart.split(":")
        val startMins = (parts.getOrNull(0)?.toIntOrNull() ?: 8) * 60 + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
        val cal = Calendar.getInstance()
        return (cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)) > (startMins + cfg.lateGraceMinutes)
    }

    fun httpGet(urlStr: String): String? {
        var c: HttpURLConnection? = null
        return try {
            c = (URL(urlStr).let { com.madrasati.gate.data.FirebaseAuthTokenHelper.openAuthenticatedConnection(it) }).apply { requestMethod = "GET"; connectTimeout = 9000; readTimeout = 9000 }
            if (c.responseCode in 200..299) BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8)).use { it.readText() } else null
        } catch (_: Exception) { null } finally { c?.disconnect() }
    }

    fun httpWrite(urlStr: String, method: String, body: String): Boolean {
        var c: HttpURLConnection? = null
        return try {
            c = (URL(urlStr).let { com.madrasati.gate.data.FirebaseAuthTokenHelper.openAuthenticatedConnection(it) }).apply {
                requestMethod = method; connectTimeout = 10000; readTimeout = 10000; doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(body) }
            c.responseCode in 200..299
        } catch (_: Exception) { false } finally { c?.disconnect() }
    }

    fun unwrapPayloadJson(raw: String?): String {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty() || t == "null") return ""
        if (t.startsWith("[")) return t
        return runCatching {
            when (val p = JSONObject(t).opt("payloadJson")) {
                is String -> p; is JSONArray -> p.toString(); is JSONObject -> p.toString(); else -> t
            }
        }.getOrDefault(t)
    }
}
