package com.madrasati.gate.data
import org.json.JSONObject
import java.util.Calendar

data class DailyGateEntry(val inTime: String = "", val inMs: Long = 0L, val inCode: String = "", val outTime: String = "", val outMs: Long = 0L)

object GateDailyLedger {
    fun parseMinutes(hhmm: String, fb: Int): Int {
        val p = hhmm.trim().split(":")
        return (p.getOrNull(0)?.toIntOrNull() ?: return fb) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
    }
    fun nowMinutes(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }
    private fun arabicDayName(dow: Int): String = when (dow) {
        Calendar.SUNDAY -> "الأحد"; Calendar.MONDAY -> "الاثنين"; Calendar.TUESDAY -> "الثلاثاء"
        Calendar.WEDNESDAY -> "الأربعاء"; Calendar.THURSDAY -> "الخميس"; Calendar.FRIDAY -> "الجمعة"
        Calendar.SATURDAY -> "السبت"; else -> ""
    }
    fun todayHolidayReason(cfg: GateConfig, todayIso: String): String? {
        if (cfg.todayHolidayDate == todayIso && cfg.todayHolidayLabel.isNotBlank()) return cfg.todayHolidayLabel
        val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        val offs = cfg.weekendDaysCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
        return if (dow in offs) "عطلة أسبوعية - ${arabicDayName(dow)}" else null
    }
    fun resolveGateWindow(cfg: GateConfig, todayIso: String): Pair<GateWindowState, String> {
        todayHolidayReason(cfg, todayIso)?.let { return GateWindowState.HOLIDAY to "يوم عطلة ($it) — التسجيل مغلق" }
        val now = nowMinutes()
        val st = parseMinutes(cfg.shiftStart, 480); val en = parseMinutes(cfg.shiftEnd, 750)
        val lateDead = st + cfg.lateGraceMinutes.coerceIn(0, 180)
        val absDead = minOf(st + cfg.absenceAfterHours.coerceIn(1, 8) * 60, en)
        val checkoutClose = en + 30
        return when {
            now < st -> GateWindowState.BEFORE_SHIFT to "خارج أوقات الدوام — يبدأ الدوام الساعة ${cfg.shiftStart}"
            now > checkoutClose -> GateWindowState.AFTER_SHIFT to "انتهى وقت الدوام (${cfg.shiftEnd}) — البوابة مغلقة"
            now >= en -> GateWindowState.CHECKOUT_WINDOW to "بوابة الانصراف مفتوحة (${cfg.shiftEnd}) — للانصراف فقط"
            now >= absDead -> GateWindowState.ABSENT_CUTOFF to "تجاوز مهلة الدوام (${cfg.absenceAfterHours} ساعة) — يُحتسب غياباً"
            now > lateDead -> GateWindowState.LATE to "فترة التأخير — يُحتسب دخولاً متأخراً"
            else -> GateWindowState.ON_TIME to "بوابة الحضور مفتوحة • دوام ${cfg.shiftTypeArabic}"
        }
    }
    fun isCheckoutOpen(cfg: GateConfig): Boolean {
        val en = parseMinutes(cfg.shiftEnd, 750); return nowMinutes() in en..(en + 30)
    }
    fun get(store: GateLocalAndHttp, dateIso: String, pid: String): DailyGateEntry? {
        val o = runCatching { JSONObject(store.prefs.getString("daily_ledger_$dateIso", "{}") ?: "{}") }.getOrNull()?.optJSONObject(pid) ?: return null
        return DailyGateEntry(o.optString("inTime"), o.optLong("inMs"), o.optString("inCode"), o.optString("outTime"), o.optLong("outMs"))
    }
    fun save(store: GateLocalAndHttp, dateIso: String, pid: String, e: DailyGateEntry) {
        val r = runCatching { JSONObject(store.prefs.getString("daily_ledger_$dateIso", "{}") ?: "{}") }.getOrDefault(JSONObject())
        r.put(pid, JSONObject().put("inTime", e.inTime).put("inMs", e.inMs).put("inCode", e.inCode).put("outTime", e.outTime).put("outMs", e.outMs))
        store.prefs.edit().putString("daily_ledger_$dateIso", r.toString()).apply()
    }
}
