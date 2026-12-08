package com.madrasati.gate.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class ResolvedSchoolInfo(
    val schoolId: String,
    val schoolName: String,
    val adminUsername: String = "",
    val adminPasswordPlain: String = "",
    val adminPasswordHash: String = ""
)

object GateRegistryResolver {
    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun resolve(store: GateLocalAndHttp, rawCode: String): ResolvedSchoolInfo? {
        val clean = rawCode.trim()
        if (clean.isEmpty()) return null

        // 1) Search schools_registry.json (handles payloadJson array or direct map/array)
        val regRaw = store.unwrapPayloadJson(store.httpGet("${GateFirebaseConfig.DATABASE_URL}/schools_registry.json"))
        val fromReg = searchRegistryJson(regRaw, clean)
        if (fromReg != null) return fromReg

        // 2) Fallback: search school_licenses_registry.json & school_licenses.json
        for (node in listOf("school_licenses_registry.json", "school_licenses.json")) {
            val raw = store.httpGet("${GateFirebaseConfig.DATABASE_URL}/$node") ?: continue
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: continue
            val direct = obj.optJSONObject(clean) ?: obj.optJSONObject(clean.uppercase())
            val found = direct ?: run {
                var hit: JSONObject? = null
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val item = obj.optJSONObject(keys.next()) ?: continue
                    if (item.optString("code").trim().equals(clean, true)) { hit = item; break }
                }
                hit
            }
            val sid = found?.optString("schoolId")?.trim().orEmpty()
                .ifBlank { found?.optString("usedBySchoolId")?.trim().orEmpty() }
            if (sid.isNotBlank()) {
                val bySid = searchRegistryJson(regRaw, sid)
                return bySid ?: ResolvedSchoolInfo(sid, found?.optString("schoolName")?.ifBlank { sid } ?: sid)
            }
        }
        return null
    }

    private fun searchRegistryJson(unwrapped: String, query: String): ResolvedSchoolInfo? {
        if (unwrapped.isBlank()) return null
        val list = mutableListOf<JSONObject>()
        runCatching { val a = JSONArray(unwrapped); for (i in 0 until a.length()) a.optJSONObject(i)?.let(list::add) }
        if (list.isEmpty()) {
            runCatching { val o = JSONObject(unwrapped); val ks = o.keys(); while (ks.hasNext()) o.optJSONObject(ks.next())?.let(list::add) }
        }
        for (o in list) {
            val sid = o.optString("schoolId").trim()
            val c1 = o.optString("schoolActivationCode").trim()
            val c2 = o.optString("activationCode").trim()
            val c3 = o.optString("schoolCode").trim()
            if (query.equals(sid, true) || query.equals(c1, true) || query.equals(c2, true) || query.equals(c3, true)) {
                return ResolvedSchoolInfo(
                    schoolId = sid.ifBlank { query },
                    schoolName = o.optString("schoolName").ifBlank { sid },
                    adminUsername = o.optString("adminUsername").trim(),
                    adminPasswordPlain = o.optString("adminPasswordPlain").trim(),
                    adminPasswordHash = o.optString("adminPasswordHash").trim()
                )
            }
        }
        return null
    }
}
