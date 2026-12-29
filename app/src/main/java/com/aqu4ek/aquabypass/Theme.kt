package com.aqu4ek.aquabypass

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color

/** App theme, accent palette and launcher icon settings. */
object Theme {

    val KEYS = arrayOf(
        "purple", "blue", "cyan", "teal", "green", "lime",
        "yellow", "orange", "red", "pink", "indigo", "magenta"
    )
    val LABELS = arrayOf(
        "Фиолетовый", "Синий", "Голубой", "Бирюзовый", "Зелёный", "Лаймовый",
        "Жёлтый", "Оранжевый", "Красный", "Розовый", "Индиго", "Малиновый"
    )
    val HEXES = arrayOf(
        "#A855F7", "#3B82F6", "#22D3EE", "#14B8A6", "#4ADE80", "#A3E635",
        "#FACC15", "#FB923C", "#F87171", "#F472B6", "#818CF8", "#E879F9"
    )

    private const val PREFS = "aqua_settings"
    private const val KEY_DARK = "dark_theme"
    private const val KEY_ACCENT = "accent_key"
    private const val KEY_ICON_BG = "icon_bg"
    private const val KEY_ICON_COLOR = "icon_color"

    @Volatile
    var dark = true
        private set
    @Volatile
    var accentKey = "purple"
        private set
    @Volatile
    var iconBg = "dark"
        private set
    @Volatile
    var iconColorKey = "purple"
        private set
    @Volatile
    var accent = 0xFFA855F7.toInt()
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        val sp = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        dark = sp.getBoolean(KEY_DARK, true)
        accentKey = validKey(sp.getString(KEY_ACCENT, "purple"))
        iconBg = if ("light" == sp.getString(KEY_ICON_BG, "dark")) "light" else "dark"
        iconColorKey = validKey(sp.getString(KEY_ICON_COLOR, "purple"))
        accent = Color.parseColor(hex(accentKey))
        loaded = true
    }

    fun validKey(key: String?): String =
        if (key != null && KEYS.contains(key)) key else "purple"

    fun hex(key: String): String {
        for (i in KEYS.indices) {
            if (KEYS[i] == key) return HEXES[i]
        }
        return HEXES[0]
    }

    fun label(key: String): String {
        for (i in KEYS.indices) {
            if (KEYS[i] == key) return LABELS[i]
        }
        return LABELS[0]
    }

    fun colorOf(key: String): Int = Color.parseColor(hex(key))

    fun signature(): String = (if (dark) "d" else "l") + "|" + accentKey

    fun apply(context: Context) {
        load(context)
        applyColors()
    }

    fun applyColors() {
        accent = colorOf(accentKey)
        if (dark) {
            MainActivity.BG = 0xFF0B0812.toInt()
            MainActivity.CARD = 0xFF191224.toInt()
            MainActivity.CARD2 = 0xFF120D1C.toInt()
            MainActivity.SERVER_BG = 0xFF1E1530.toInt()
            MainActivity.BORDER = 0xFF35254F.toInt()
            MainActivity.ACCENT = accent
            MainActivity.ACCENT_DARK = darken(accent, 0.62f)
            MainActivity.CARD_ACTIVE = blend(0xFF191224.toInt(), accent, 0.30f)
            MainActivity.TEXT = 0xFFF4EEFF.toInt()
            MainActivity.MUTED = 0xFF9C8FB5.toInt()
            MainActivity.FOOTER_TEXT = 0xFF7E7396.toInt()
            MainActivity.DANGER = 0xFFFF6B8A.toInt()
            MainActivity.INPUT_BG = 0xFF120D1C.toInt()
            MainActivity.INPUT_BORDER = 0xFF3B2A5A.toInt()
        } else {
            MainActivity.BG = 0xFFF5F2FA.toInt()
            MainActivity.CARD = 0xFFFFFFFF.toInt()
            MainActivity.CARD2 = 0xFFEFEAF7.toInt()
            MainActivity.SERVER_BG = 0xFFF8F5FD.toInt()
            MainActivity.BORDER = 0xFFDDD4EE.toInt()
            MainActivity.ACCENT = darken(accent, 0.62f)
            MainActivity.ACCENT_DARK = darken(accent, 0.78f)
            MainActivity.CARD_ACTIVE = blend(0xFFFFFFFF.toInt(), accent, 0.24f)
            MainActivity.TEXT = 0xFF1C1328.toInt()
            MainActivity.MUTED = 0xFF665A7E.toInt()
            MainActivity.FOOTER_TEXT = 0xFF857AA0.toInt()
            MainActivity.DANGER = 0xFFD93A4E.toInt()
            MainActivity.INPUT_BG = 0xFFFFFFFF.toInt()
            MainActivity.INPUT_BORDER = 0xFFD5CBE8.toInt()
        }
    }

    fun blend(base: Int, over: Int, t: Float): Int {
        val r = (Color.red(base) * (1 - t) + Color.red(over) * t).toInt()
        val g = (Color.green(base) * (1 - t) + Color.green(over) * t).toInt()
        val b = (Color.blue(base) * (1 - t) + Color.blue(over) * t).toInt()
        return Color.rgb(r, g, b)
    }

    fun darken(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt(),
        (Color.green(color) * factor).toInt(),
        (Color.blue(color) * factor).toInt()
    )

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun setDark(context: Context, value: Boolean) {
        dark = value
        prefs(context).edit().putBoolean(KEY_DARK, value).apply()
        applyColors()
    }

    fun setAccent(context: Context, key: String) {
        accentKey = validKey(key)
        accent = colorOf(accentKey)
        prefs(context).edit().putString(KEY_ACCENT, accentKey).apply()
        applyColors()
    }

    fun setIconBg(context: Context, bg: String) {
        iconBg = if ("light" == bg) "light" else "dark"
        prefs(context).edit().putString(KEY_ICON_BG, iconBg).apply()
        applyIcon(context)
    }

    fun setIconColor(context: Context, key: String) {
        iconColorKey = validKey(key)
        prefs(context).edit().putString(KEY_ICON_COLOR, iconColorKey).apply()
        applyIcon(context)
    }

    /** Switches the enabled launcher alias to the selected background/color icon. */
    fun applyIcon(context: Context) {
        try {
            val pm = context.packageManager
            val pkg = context.packageName
            for (bg in arrayOf("dark", "light")) {
                for (key in KEYS) {
                    val cls = "$pkg.Icon_${bg}_$key"
                    val enable = bg == iconBg && key == iconColorKey
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, cls),
                        if (enable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        } catch (_: Exception) {
        }
    }
}
