package com.aqu4ek.aquabypass;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;

/** App theme, accent palette and launcher icon settings. */
final class Theme {

    static final String[] KEYS = {
        "purple", "blue", "cyan", "teal", "green", "lime",
        "yellow", "orange", "red", "pink", "indigo", "magenta"
    };
    static final String[] LABELS = {
        "Фиолетовый", "Синий", "Голубой", "Бирюзовый", "Зелёный", "Лаймовый",
        "Жёлтый", "Оранжевый", "Красный", "Розовый", "Индиго", "Малиновый"
    };
    static final String[] HEXES = {
        "#A855F7", "#3B82F6", "#22D3EE", "#14B8A6", "#4ADE80", "#A3E635",
        "#FACC15", "#FB923C", "#F87171", "#F472B6", "#818CF8", "#E879F9"
    };

    private static final String PREFS = "aqua_settings";
    private static final String KEY_DARK = "dark_theme";
    private static final String KEY_ACCENT = "accent_key";
    private static final String KEY_ICON_BG = "icon_bg";
    private static final String KEY_ICON_COLOR = "icon_color";

    static boolean dark = true;
    static String accentKey = "purple";
    static String iconBg = "dark";
    static String iconColorKey = "purple";
    static int accent = 0xFFA855F7;
    private static boolean loaded = false;

    private Theme() {
    }

    static void load(Context context) {
        if (loaded) return;
        SharedPreferences sp = context.getApplicationContext()
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        dark = sp.getBoolean(KEY_DARK, true);
        accentKey = validKey(sp.getString(KEY_ACCENT, "purple"));
        iconBg = "light".equals(sp.getString(KEY_ICON_BG, "dark")) ? "light" : "dark";
        iconColorKey = validKey(sp.getString(KEY_ICON_COLOR, "purple"));
        accent = Color.parseColor(hex(accentKey));
        loaded = true;
    }

    static String validKey(String key) {
        if (key != null) {
            for (String k : KEYS) if (k.equals(key)) return k;
        }
        return "purple";
    }

    static String hex(String key) {
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(key)) return HEXES[i];
        }
        return HEXES[0];
    }

    static String label(String key) {
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(key)) return LABELS[i];
        }
        return LABELS[0];
    }

    static int colorOf(String key) {
        return Color.parseColor(hex(key));
    }

    static String signature() {
        return (dark ? "d" : "l") + "|" + accentKey;
    }

    static void apply(Context context) {
        load(context);
        applyColors();
    }

    static void applyColors() {
        accent = colorOf(accentKey);
        if (dark) {
            MainActivity.BG = 0xFF0B0812;
            MainActivity.CARD = 0xFF191224;
            MainActivity.CARD2 = 0xFF120D1C;
            MainActivity.SERVER_BG = 0xFF1E1530;
            MainActivity.BORDER = 0xFF35254F;
            MainActivity.ACCENT = accent;
            MainActivity.ACCENT_DARK = darken(accent, 0.62f);
            MainActivity.CARD_ACTIVE = blend(0xFF191224, accent, 0.30f);
            MainActivity.TEXT = 0xFFF4EEFF;
            MainActivity.MUTED = 0xFF9C8FB5;
            MainActivity.FOOTER_TEXT = 0xFF7E7396;
            MainActivity.DANGER = 0xFFFF6B8A;
            MainActivity.INPUT_BG = 0xFF120D1C;
            MainActivity.INPUT_BORDER = 0xFF3B2A5A;
        } else {
            MainActivity.BG = 0xFFF5F2FA;
            MainActivity.CARD = 0xFFFFFFFF;
            MainActivity.CARD2 = 0xFFEFEAF7;
            MainActivity.SERVER_BG = 0xFFF8F5FD;
            MainActivity.BORDER = 0xFFDDD4EE;
            MainActivity.ACCENT = darken(accent, 0.62f);
            MainActivity.ACCENT_DARK = darken(accent, 0.78f);
            MainActivity.CARD_ACTIVE = blend(0xFFFFFFFF, accent, 0.24f);
            MainActivity.TEXT = 0xFF1C1328;
            MainActivity.MUTED = 0xFF665A7E;
            MainActivity.FOOTER_TEXT = 0xFF857AA0;
            MainActivity.DANGER = 0xFFD93A4E;
            MainActivity.INPUT_BG = 0xFFFFFFFF;
            MainActivity.INPUT_BORDER = 0xFFD5CBE8;
        }
    }

    static int blend(int base, int over, float t) {
        int r = (int) (Color.red(base) * (1 - t) + Color.red(over) * t);
        int g = (int) (Color.green(base) * (1 - t) + Color.green(over) * t);
        int b = (int) (Color.blue(base) * (1 - t) + Color.blue(over) * t);
        return Color.rgb(r, g, b);
    }

    static int darken(int color, float factor) {
        return Color.rgb((int) (Color.red(color) * factor),
            (int) (Color.green(color) * factor), (int) (Color.blue(color) * factor));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static void setDark(Context context, boolean value) {
        dark = value;
        prefs(context).edit().putBoolean(KEY_DARK, value).apply();
        applyColors();
    }

    static void setAccent(Context context, String key) {
        accentKey = validKey(key);
        accent = colorOf(accentKey);
        prefs(context).edit().putString(KEY_ACCENT, accentKey).apply();
        applyColors();
    }

    static void setIconBg(Context context, String bg) {
        iconBg = "light".equals(bg) ? "light" : "dark";
        prefs(context).edit().putString(KEY_ICON_BG, iconBg).apply();
        applyIcon(context);
    }

    static void setIconColor(Context context, String key) {
        iconColorKey = validKey(key);
        prefs(context).edit().putString(KEY_ICON_COLOR, iconColorKey).apply();
        applyIcon(context);
    }

    /** Switches the enabled launcher alias to the selected background/color icon. */
    static void applyIcon(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            String pkg = context.getPackageName();
            for (String bg : new String[]{"dark", "light"}) {
                for (String key : KEYS) {
                    String cls = pkg + ".Icon_" + bg + "_" + key;
                    boolean enable = bg.equals(iconBg) && key.equals(iconColorKey);
                    pm.setComponentEnabledSetting(
                        new ComponentName(pkg, cls),
                        enable ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    );
                }
            }
        } catch (Exception ignored) {
        }
    }
}
