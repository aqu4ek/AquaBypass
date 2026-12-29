package com.aqu4ek.aquabypass;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class PersonalServer {
    String id;
    String name;
    String primary;
    String secondary;
    String info;

    PersonalServer(String id, String name, String primary, String secondary, String info) {
        this.id = id;
        this.name = name;
        this.primary = primary;
        this.secondary = secondary;
        this.info = info == null ? "" : info;
    }
}

final class PersonalTab {
    String id;
    String name;
    String description;
    final List<PersonalServer> servers = new ArrayList<>();

    PersonalTab(String id, String name, String description) {
        this.id = id;
        this.name = name;
        this.description = description == null ? "" : description;
    }
}

final class PersonalFolder {
    String id;
    String name;
    final List<PersonalTab> tabs = new ArrayList<>();

    PersonalFolder(String id, String name) {
        this.id = id;
        this.name = name;
    }
}

final class PersonalStore {
    private static final String PREFS = "aqua_personal";
    private static final String KEY = "data";

    private PersonalStore() {
    }

    static String newId(String prefix) {
        return prefix + "_" + System.currentTimeMillis() + "_" + (int) (Math.random() * 100000);
    }

    static List<PersonalFolder> load(Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY, null);
        if (raw != null) {
            try {
                List<PersonalFolder> parsed = parse(raw);
                if (parsed != null) return parsed;
            } catch (Exception ignored) {
            }
        }
        List<PersonalFolder> defaults = createDefaults(context);
        save(context, defaults);
        return defaults;
    }

    private static List<PersonalFolder> createDefaults(Context context) {
        PersonalFolder folder = new PersonalFolder("folder_my", "Мои DNS");
        PersonalTab tab = new PersonalTab("tab_default", "Стандартные", "Базовые проверенные DNS-серверы");
        for (DnsEntry e : DnsStore.presets()) {
            tab.servers.add(new PersonalServer("p_" + e.id, e.name, e.primary, e.secondary,
                "Проверенный публичный DNS-сервер " + e.name + " (" + e.primary + ")."));
        }
        for (DnsEntry e : DnsStore.custom(context)) {
            tab.servers.add(new PersonalServer("c_" + e.id, e.name, e.primary, e.secondary,
                "Ваш личный DNS-сервер (" + e.primary + ")."));
        }
        folder.tabs.add(tab);
        List<PersonalFolder> list = new ArrayList<>();
        list.add(folder);
        return list;
    }

    static void save(Context context, List<PersonalFolder> folders) {
        JSONArray arr = new JSONArray();
        try {
            for (PersonalFolder f : folders) {
                JSONObject fo = new JSONObject();
                fo.put("id", f.id);
                fo.put("name", f.name);
                JSONArray tabsArr = new JSONArray();
                for (PersonalTab t : f.tabs) {
                    JSONObject to = new JSONObject();
                    to.put("id", t.id);
                    to.put("name", t.name);
                    to.put("description", t.description);
                    JSONArray serversArr = new JSONArray();
                    for (PersonalServer s : t.servers) {
                        JSONObject so = new JSONObject();
                        so.put("id", s.id);
                        so.put("name", s.name);
                        so.put("primary", s.primary);
                        so.put("secondary", s.secondary == null ? "" : s.secondary);
                        so.put("info", s.info);
                        serversArr.put(so);
                    }
                    to.put("servers", serversArr);
                    tabsArr.put(to);
                }
                fo.put("tabs", tabsArr);
                arr.put(fo);
            }
        } catch (Exception ignored) {
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply();
    }

    private static List<PersonalFolder> parse(String raw) throws Exception {
        Object root = new org.json.JSONTokener(raw).nextValue();
        JSONArray arr;
        if (root instanceof JSONArray) {
            arr = (JSONArray) root;
        } else if (root instanceof JSONObject) {
            arr = ((JSONObject) root).optJSONArray("folders");
            if (arr == null) return null;
        } else {
            return null;
        }
        List<PersonalFolder> folders = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject fo = arr.optJSONObject(i);
            if (fo == null) continue;
            String fid = fo.optString("id");
            String fname = fo.optString("name");
            if (fid.isEmpty() || fname.isEmpty()) continue;
            PersonalFolder folder = new PersonalFolder(fid, fname);
            JSONArray tabsArr = fo.optJSONArray("tabs");
            if (tabsArr != null) {
                for (int j = 0; j < tabsArr.length(); j++) {
                    JSONObject to = tabsArr.optJSONObject(j);
                    if (to == null) continue;
                    String tid = to.optString("id");
                    String tname = to.optString("name");
                    if (tid.isEmpty() || tname.isEmpty()) continue;
                    PersonalTab tab = new PersonalTab(tid, tname, to.optString("description"));
                    JSONArray serversArr = to.optJSONArray("servers");
                    if (serversArr != null) {
                        for (int k = 0; k < serversArr.length(); k++) {
                            JSONObject so = serversArr.optJSONObject(k);
                            if (so == null) continue;
                            String sid = so.optString("id");
                            String sname = so.optString("name");
                            String primary = so.optString("primary");
                            if (sid.isEmpty() || sname.isEmpty() || primary.isEmpty()) continue;
                            String secondary = so.optString("secondary");
                            if (secondary.trim().isEmpty()) secondary = null;
                            tab.servers.add(new PersonalServer(sid, sname, primary, secondary, so.optString("info")));
                        }
                    }
                    folder.tabs.add(tab);
                }
            }
            folders.add(folder);
        }
        return folders;
    }
}
