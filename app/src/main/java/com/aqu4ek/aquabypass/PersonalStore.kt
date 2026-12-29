package com.aqu4ek.aquabypass

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

class PersonalServer(
    var id: String,
    var name: String,
    var primary: String,
    var secondary: String?,
    info: String?
) {
    var info: String = info ?: ""
}

class PersonalTab(
    var id: String,
    var name: String,
    description: String?
) {
    var description: String = description ?: ""
    val servers: MutableList<PersonalServer> = ArrayList()
}

class PersonalFolder(
    var id: String,
    var name: String
) {
    val tabs: MutableList<PersonalTab> = ArrayList()
}

object PersonalStore {
    private const val PREFS = "aqua_personal"
    private const val KEY = "data"

    fun newId(prefix: String): String =
        prefix + "_" + System.currentTimeMillis() + "_" + (Math.random() * 100000).toInt()

    fun load(context: Context): MutableList<PersonalFolder> {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = sp.getString(KEY, null)
        if (raw != null) {
            try {
                val parsed = parse(raw)
                if (parsed != null) return parsed
            } catch (_: Exception) {
            }
        }
        val defaults = createDefaults(context)
        save(context, defaults)
        return defaults
    }

    private fun createDefaults(context: Context): MutableList<PersonalFolder> {
        val folder = PersonalFolder("folder_my", "Мои DNS")
        val tab = PersonalTab("tab_default", "Стандартные", "Базовые проверенные DNS-серверы")
        for (e in DnsStore.presets()) {
            tab.servers.add(
                PersonalServer(
                    "p_" + e.id, e.name, e.primary, e.secondary,
                    "Проверенный публичный DNS-сервер ${e.name} (${e.primary})."
                )
            )
        }
        for (e in DnsStore.custom(context)) {
            tab.servers.add(
                PersonalServer(
                    "c_" + e.id, e.name, e.primary, e.secondary,
                    "Ваш личный DNS-сервер (${e.primary})."
                )
            )
        }
        folder.tabs.add(tab)
        val list = ArrayList<PersonalFolder>()
        list.add(folder)
        return list
    }

    fun save(context: Context, folders: List<PersonalFolder>) {
        val arr = JSONArray()
        try {
            for (f in folders) {
                val fo = JSONObject()
                fo.put("id", f.id)
                fo.put("name", f.name)
                val tabsArr = JSONArray()
                for (t in f.tabs) {
                    val to = JSONObject()
                    to.put("id", t.id)
                    to.put("name", t.name)
                    to.put("description", t.description)
                    val serversArr = JSONArray()
                    for (s in t.servers) {
                        val so = JSONObject()
                        so.put("id", s.id)
                        so.put("name", s.name)
                        so.put("primary", s.primary)
                        so.put("secondary", s.secondary ?: "")
                        so.put("info", s.info)
                        serversArr.put(so)
                    }
                    to.put("servers", serversArr)
                    tabsArr.put(to)
                }
                fo.put("tabs", tabsArr)
                arr.put(fo)
            }
        } catch (_: Exception) {
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    private fun parse(raw: String): MutableList<PersonalFolder>? {
        val root = JSONTokener(raw).nextValue()
        val node = when (root) {
            is JSONArray -> root
            is JSONObject -> root.optJSONArray("folders")
            else -> null
        }
        if (node == null) return null
        val arr: JSONArray = node
        val folders = ArrayList<PersonalFolder>()
        for (i in 0 until arr.length()) {
            val fo = arr.optJSONObject(i) ?: continue
            val fid = fo.optString("id")
            val fname = fo.optString("name")
            if (fid.isEmpty() || fname.isEmpty()) continue
            val folder = PersonalFolder(fid, fname)
            val tabsArr = fo.optJSONArray("tabs")
            if (tabsArr != null) {
                for (j in 0 until tabsArr.length()) {
                    val to = tabsArr.optJSONObject(j) ?: continue
                    val tid = to.optString("id")
                    val tname = to.optString("name")
                    if (tid.isEmpty() || tname.isEmpty()) continue
                    val tab = PersonalTab(tid, tname, to.optString("description"))
                    val serversArr = to.optJSONArray("servers")
                    if (serversArr != null) {
                        for (k in 0 until serversArr.length()) {
                            val so = serversArr.optJSONObject(k) ?: continue
                            val sid = so.optString("id")
                            val sname = so.optString("name")
                            val primary = so.optString("primary")
                            if (sid.isEmpty() || sname.isEmpty() || primary.isEmpty()) continue
                            var secondary: String? = so.optString("secondary")
                            if (secondary != null && secondary.trim().isEmpty()) secondary = null
                            tab.servers.add(
                                PersonalServer(sid, sname, primary, secondary, so.optString("info"))
                            )
                        }
                    }
                    folder.tabs.add(tab)
                }
            }
            folders.add(folder)
        }
        return folders
    }
}
