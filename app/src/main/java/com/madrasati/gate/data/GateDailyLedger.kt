package com.madrasati.gate.data
import org.json.JSONObject
import java.util.Calendar

data class DailyGateEntry(val inTime: String = "", val inMs: Long = 0L, val inCode: String = "", val outTime: String = "", val outMs: Long = 0L)

object GateDailyLedger {
    fun parseMinutes(hhmm: String, fb: Int): Int {
        val p = hhmm.trim().split(":")
        return (p.getOrNull(0)?.toIntOrNull() ?: return fb) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
    }
    fun isCheckoutOpen(cfg: GateConfig): Boolean {
        val c = Calendar.getInstance(); val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val st = parseMinutes(cfg.shiftStart, 480); val en = parseMinutes(cfg.shiftEnd, 780)
        return if (en >= st) now >= en else (now >= en && now < st)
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
