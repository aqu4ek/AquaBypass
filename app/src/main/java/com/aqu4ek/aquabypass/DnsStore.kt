package com.aqu4ek.aquabypass

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet6Address
import java.net.InetAddress

data class DnsEntry(
    val id: String,
    val name: String,
    val primary: String,
    val secondary: String?,
    val custom: Boolean
)

object DnsStore {
    private const val PREFS = "aqua_dns_store"
    private const val KEY_CUSTOM = "custom_entries"
    private const val KEY_ACTIVE_ID = "active_id"

    fun presets(): List<DnsEntry> = listOf(
        DnsEntry("preset_cloudflare", "Cloudflare", "1.1.1.1", "1.0.0.1", false),
        DnsEntry("preset_google", "Google DNS", "8.8.8.8", "8.8.4.4", false),
        DnsEntry("preset_adguard", "AdGuard DNS", "94.140.14.14", "94.140.15.15", false),
        DnsEntry("preset_adguard_family", "AdGuard Family", "94.140.14.15", "94.140.15.16", false),
        DnsEntry("preset_quad9", "Quad9", "9.9.9.9", "149.112.112.112", false),
        DnsEntry("preset_cloudflare_family", "Cloudflare Family", "1.1.1.3", "1.0.0.3", false),
        DnsEntry("preset_opendns", "OpenDNS", "208.67.222.222", "208.67.220.220", false),
        DnsEntry("preset_yandex", "Yandex DNS", "77.88.8.8", "77.88.8.1", false),
        DnsEntry("preset_comss", "Comss.one DNS", "83.220.169.155", "92.38.152.163", false),
        DnsEntry("preset_dnswatch", "DNS.WATCH", "84.200.69.80", "84.200.70.40", false)
    )

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun custom(context: Context): MutableList<DnsEntry> {
        val result = ArrayList<DnsEntry>()
        val raw = prefs(context).getString(KEY_CUSTOM, null) ?: return result
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val name = o.optString("name")
                val primary = o.optString("primary")
                var secondary: String? = o.optString("secondary")
                if (secondary != null && secondary.trim().isEmpty()) secondary = null
                if (id.isNotEmpty() && name.isNotEmpty() && primary.isNotEmpty()) {
                    result.add(DnsEntry(id, name, primary, secondary, true))
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun all(context: Context): List<DnsEntry> {
        val list = ArrayList(presets())
        list.addAll(custom(context))
        return list
    }

    fun addCustom(context: Context, entry: DnsEntry) {
        val list = ArrayList(custom(context))
        list.add(entry)
        saveCustom(context, list)
    }

    fun removeCustom(context: Context, id: String) {
        val list = custom(context)
        list.removeAll { it.id == id }
        saveCustom(context, list)
    }

    private fun saveCustom(context: Context, list: List<DnsEntry>) {
        val arr = JSONArray()
        for (e in list) {
            try {
                val o = JSONObject()
                o.put("id", e.id)
                o.put("name", e.name)
                o.put("primary", e.primary)
                o.put("secondary", e.secondary ?: "")
                arr.put(o)
            } catch (_: Exception) {
            }
        }
        prefs(context).edit().putString(KEY_CUSTOM, arr.toString()).apply()
    }

    fun activeId(context: Context): String? =
        prefs(context).getString(KEY_ACTIVE_ID, null)

    fun setActiveId(context: Context, id: String?) {
        val ed = prefs(context).edit()
        if (id == null) ed.remove(KEY_ACTIVE_ID) else ed.putString(KEY_ACTIVE_ID, id)
        ed.apply()
    }

    /** Accepts IPv4, IPv6 or a DNS hostname such as dns.nullsproxy.com. */
    fun isValidHost(input: String?): Boolean {
        if (input == null) return false
        val s = input.trim()
        if (s.isEmpty() || s.length > 253) return false
        var dots = 0
        for (c in s) if (c == '.') dots++
        if (s.indexOf(':') >= 0 || dots == 3) {
            return isValidIp(s)
        }
        val labels = s.split(".")
        if (labels.size < 2) return false
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) return false
            if (label.startsWith("-") || label.endsWith("-")) return false
            for (c in label) {
                if (!((c in 'a'..'z') || (c in 'A'..'Z') || (c in '0'..'9') || c == '-')) {
                    return false
                }
            }
        }
        val tld = labels[labels.size - 1]
        for (c in tld) {
            if (!((c in 'a'..'z') || (c in 'A'..'Z'))) return false
        }
        return true
    }

    fun isValidIp(input: String): Boolean {
        val s = input.trim()
        if (s.isEmpty() || s.length > 45) return false
        if (s.indexOf(':') >= 0) {
            if (!s.matches(Regex("^[0-9a-fA-F:.]+$"))) return false
            return try {
                InetAddress.getByName(s) is Inet6Address
            } catch (_: Exception) {
                false
            }
        }
        val parts = s.split(".")
        if (parts.size != 4) return false
        for (p in parts) {
            if (p.isEmpty() || p.length > 3) return false
            for (c in p) {
                if (!Character.isDigit(c)) return false
            }
            try {
                val v = Integer.parseInt(p)
                if (v < 0 || v > 255) return false
            } catch (_: NumberFormatException) {
                return false
            }
        }
        return true
    }
}
