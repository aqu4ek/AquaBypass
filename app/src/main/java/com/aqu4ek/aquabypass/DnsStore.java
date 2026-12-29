package com.aqu4ek.aquabypass;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

final class DnsEntry {
    final String id;
    final String name;
    final String primary;
    final String secondary;
    final boolean custom;

    DnsEntry(String id, String name, String primary, String secondary, boolean custom) {
        this.id = id;
        this.name = name;
        this.primary = primary;
        this.secondary = secondary;
        this.custom = custom;
    }
}

final class DnsStore {
    private static final String PREFS = "aqua_dns_store";
    private static final String KEY_CUSTOM = "custom_entries";
    private static final String KEY_ACTIVE_ID = "active_id";

    private DnsStore() {
    }

    static List<DnsEntry> presets() {
        return Arrays.asList(
            new DnsEntry("preset_cloudflare", "Cloudflare", "1.1.1.1", "1.0.0.1", false),
            new DnsEntry("preset_google", "Google DNS", "8.8.8.8", "8.8.4.4", false),
            new DnsEntry("preset_adguard", "AdGuard DNS", "94.140.14.14", "94.140.15.15", false),
            new DnsEntry("preset_adguard_family", "AdGuard Family", "94.140.14.15", "94.140.15.16", false),
            new DnsEntry("preset_quad9", "Quad9", "9.9.9.9", "149.112.112.112", false),
            new DnsEntry("preset_cloudflare_family", "Cloudflare Family", "1.1.1.3", "1.0.0.3", false),
            new DnsEntry("preset_opendns", "OpenDNS", "208.67.222.222", "208.67.220.220", false),
            new DnsEntry("preset_yandex", "Yandex DNS", "77.88.8.8", "77.88.8.1", false),
            new DnsEntry("preset_comss", "Comss.one DNS", "83.220.169.155", "92.38.152.163", false),
            new DnsEntry("preset_dnswatch", "DNS.WATCH", "84.200.69.80", "84.200.70.40", false)
        );
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static List<DnsEntry> custom(Context context) {
        List<DnsEntry> result = new ArrayList<>();
        String raw = prefs(context).getString(KEY_CUSTOM, null);
        if (raw == null) return result;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id");
                String name = o.optString("name");
                String primary = o.optString("primary");
                String secondary = o.optString("secondary");
                if (secondary != null && secondary.trim().isEmpty()) secondary = null;
                if (!id.isEmpty() && !name.isEmpty() && !primary.isEmpty()) {
                    result.add(new DnsEntry(id, name, primary, secondary, true));
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    static List<DnsEntry> all(Context context) {
        List<DnsEntry> list = new ArrayList<>(presets());
        list.addAll(custom(context));
        return list;
    }

    static void addCustom(Context context, DnsEntry entry) {
        List<DnsEntry> list = new ArrayList<>(custom(context));
        list.add(entry);
        saveCustom(context, list);
    }

    static void removeCustom(Context context, String id) {
        List<DnsEntry> list = custom(context);
        Iterator<DnsEntry> it = list.iterator();
        while (it.hasNext()) {
            if (it.next().id.equals(id)) it.remove();
        }
        saveCustom(context, list);
    }

    private static void saveCustom(Context context, List<DnsEntry> list) {
        JSONArray arr = new JSONArray();
        for (DnsEntry e : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", e.id);
                o.put("name", e.name);
                o.put("primary", e.primary);
                o.put("secondary", e.secondary == null ? "" : e.secondary);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        prefs(context).edit().putString(KEY_CUSTOM, arr.toString()).apply();
    }

    static String activeId(Context context) {
        return prefs(context).getString(KEY_ACTIVE_ID, null);
    }

    static void setActiveId(Context context, String id) {
        SharedPreferences.Editor ed = prefs(context).edit();
        if (id == null) ed.remove(KEY_ACTIVE_ID);
        else ed.putString(KEY_ACTIVE_ID, id);
        ed.apply();
    }

    /** Accepts IPv4, IPv6 or a DNS hostname such as dns.nullsproxy.com. */
    static boolean isValidHost(String input) {
        if (input == null) return false;
        String s = input.trim();
        if (s.isEmpty() || s.length() > 253) return false;
        int dots = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '.') dots++;
        if (s.indexOf(':') >= 0 || dots == 3) {
            return isValidIp(s);
        }
        String[] labels = s.split("\\.");
        if (labels.length < 2) return false;
        for (String label : labels) {
            if (label.isEmpty() || label.length() > 63) return false;
            if (label.startsWith("-") || label.endsWith("-")) return false;
            for (int i = 0; i < label.length(); i++) {
                char c = label.charAt(i);
                if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-')) {
                    return false;
                }
            }
        }
        String tld = labels[labels.length - 1];
        for (int i = 0; i < tld.length(); i++) {
            char c = tld.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'))) return false;
        }
        return true;
    }

    static boolean isValidIp(String input) {
        String s = input.trim();
        if (s.isEmpty() || s.length() > 45) return false;
        if (s.indexOf(':') >= 0) {
            if (!s.matches("^[0-9a-fA-F:.]+$")) return false;
            try {
                return InetAddress.getByName(s) instanceof Inet6Address;
            } catch (Exception e) {
                return false;
            }
        }
        String[] parts = s.split("\\.");
        if (parts.length != 4) return false;
        for (String p : parts) {
            if (p.isEmpty() || p.length() > 3) return false;
            for (int i = 0; i < p.length(); i++) {
                if (!Character.isDigit(p.charAt(i))) return false;
            }
            try {
                int v = Integer.parseInt(p);
                if (v < 0 || v > 255) return false;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }
}
