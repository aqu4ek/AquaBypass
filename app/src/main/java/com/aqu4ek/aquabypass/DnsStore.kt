package com.aqu4ek.aquabypass

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class DnsEntry(
    val id: String,
    val name: String,
    val primary: String,
    val secondary: String? = null,
    val custom: Boolean = false
)

object DnsStore {
    private const val PREFS = "aqua_dns_store"
    private const val KEY_CUSTOM = "custom_entries"
    private const val KEY_ACTIVE_ID = "active_id"

    fun presets(): List<DnsEntry> = listOf(
        DnsEntry("preset_cloudflare", "Cloudflare", "1.1.1.1", "1.0.0.1"),
        DnsEntry("preset_google", "Google DNS", "8.8.8.8", "8.8.4.4"),
        DnsEntry("preset_adguard", "AdGuard DNS", "94.140.14.14", "94.140.15.15"),
        DnsEntry("preset_adguard_family", "AdGuard Family", "94.140.14.15", "94.140.15.16"),
        DnsEntry("preset_quad9", "Quad9", "9.9.9.9", "149.112.112.112"),
        DnsEntry("preset_cloudflare_family", "Cloudflare Family", "1.1.1.3", "1.0.0.3"),
        DnsEntry("preset_opendns", "OpenDNS", "208.67.222.222", "208.67.220.220"),
        DnsEntry("preset_yandex", "Yandex DNS", "77.88.8.8", "77.88.8.1"),
        DnsEntry("preset_comss", "Comss.one DNS", "83.220.169.155", "92.38.152.163"),
        DnsEntry("preset_dnswatch", "DNS.WATCH", "84.200.69.80", "84.200.70.40")
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun custom(context: Context): List<DnsEntry> {
        val raw = prefs(context).getString(KEY_CUSTOM, null) ?: return emptyList()
        val result = mutableListOf<DnsEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val name = o.optString("name")
                val primary = o.optString("primary")
                val secondary = o.optString("secondary").ifBlank { null }
                if (id.isNotBlank() && name.isNotBlank() && primary.isNotBlank()) {
                    result.add(DnsEntry(id, name, primary, secondary, custom = true))
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun all(context: Context): List<DnsEntry> = presets() + custom(context)

    fun addCustom(context: Context, entry: DnsEntry) {
        val list = custom(context).toMutableList()
        list.add(entry)
        saveCustom(context, list)
    }

    fun removeCustom(context: Context, id: String) {
        val list = custom(context).filterNot { it.id == id }
        saveCustom(context, list)
    }

    private fun saveCustom(context: Context, list: List<DnsEntry>) {
        val arr = JSONArray()
        for (e in list) {
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("name", e.name)
                put("primary", e.primary)
                put("secondary", e.secondary ?: "")
            })
        }
        prefs(context).edit().putString(KEY_CUSTOM, arr.toString()).apply()
    }

    fun activeId(context: Context): String? =
        prefs(context).getString(KEY_ACTIVE_ID, null)

    fun setActiveId(context: Context, id: String?) {
        prefs(context).edit().apply {
            if (id == null) remove(KEY_ACTIVE_ID) else putString(KEY_ACTIVE_ID, id)
        }.apply()
    }

    fun isValidIp(input: String): Boolean {
        val s = input.trim()
        if (s.isEmpty() || s.length > 45) return false
        if (s.contains(':')) {
            if (!s.matches(Regex("^[0-9a-fA-F:.]+$"))) return false
            return try {
                val addr = java.net.InetAddress.getByName(s)
                addr is java.net.Inet6Address
            } catch (_: Exception) {
                false
            }
        }
        val parts = s.split('.')
        if (parts.size != 4) return false
        return parts.all { p ->
            p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && p.toInt() in 0..255
        }
    }
}
