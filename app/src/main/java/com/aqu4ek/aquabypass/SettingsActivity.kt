package com.aqu4ek.aquabypass

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {

    private var appliedIconBg: String? = null
    private var appliedIconColor: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.apply(this)
        appliedIconBg = Theme.iconBg
        appliedIconColor = Theme.iconColorKey
        rebuild()
    }

    override fun onResume() {
        super.onResume()
        Theme.applyColors()
        rebuild()
    }

    private fun rebuild() {
        setContentView(buildRoot())
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(fill: Int, radiusDp: Int, strokeColor: Int, strokeWidthDp: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(radiusDp).toFloat()
        d.setColor(fill)
        if (strokeWidthDp > 0) d.setStroke(dp(strokeWidthDp), strokeColor)
        return d
    }

    private fun tv(text: String, sizeSp: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(color)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        return t
    }

    private fun lpMatchWrap(topMargin: Int, bottomMargin: Int): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        p.topMargin = topMargin
        p.bottomMargin = bottomMargin
        return p
    }

    private fun isIconChanged(): Boolean =
        !(Theme.iconBg == appliedIconBg && Theme.iconColorKey == appliedIconColor)

    private fun restartApp() {
        Theme.applyIcon(this)
        try {
            val intent = packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(intent)
            }
        } catch (_: Exception) {
        }
        finishAffinity()
    }

    private fun buildRestartBar(): View {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(16), dp(12), dp(16), dp(12))
        bar.background = rounded(MainActivity.CARD, 16, MainActivity.ACCENT, 1)

        val msg = tv("Для применения иконки нужен перезапуск", 12f, MainActivity.TEXT, true)
        msg.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        bar.addView(msg)

        val restart = tv("Перезапустить", 13f, MainActivity.CARD, true)
        restart.gravity = Gravity.CENTER
        restart.setPadding(dp(12), dp(9), dp(12), dp(9))
        restart.background = RippleDrawable(
            ColorStateList.valueOf(0x44FFFFFF),
            rounded(MainActivity.ACCENT, 12, MainActivity.ACCENT, 0),
            null
        )
        restart.isClickable = true
        restart.isFocusable = true
        restart.setOnClickListener { restartApp() }
        val rlp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        rlp.marginStart = dp(10)
        bar.addView(restart, rlp)

        val barLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        barLp.setMargins(dp(14), dp(8), dp(14), dp(14))
        bar.layoutParams = barLp
        return bar
    }

    private fun buildRoot(): View {
        val wrapper = LinearLayout(this)
        wrapper.orientation = LinearLayout.VERTICAL
        wrapper.setBackgroundColor(MainActivity.BG)

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(MainActivity.BG)
        scroll.isFillViewport = true

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18), dp(16), dp(18), dp(28))
        scroll.addView(root)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val back = tv("‹", 30f, MainActivity.ACCENT, true)
        back.gravity = Gravity.CENTER
        back.setPadding(dp(4), 0, dp(14), dp(6))
        back.isClickable = true
        back.setOnClickListener { finish() }
        header.addView(back)
        header.addView(
            tv("Настройки", 22f, MainActivity.TEXT, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(header)

        root.addView(buildThemeCard())
        root.addView(buildAccentCard())
        root.addView(buildIconCard())

        scroll.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        )
        wrapper.addView(scroll)
        if (isIconChanged()) {
            wrapper.addView(buildRestartBar())
        }
        return wrapper
    }

    private fun sectionCard(title: String): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(15), dp(14), dp(15), dp(14))
        card.background = rounded(MainActivity.CARD, 16, MainActivity.BORDER, 1)
        card.layoutParams = lpMatchWrap(dp(14), 0)
        val label = tv(title, 11f, MainActivity.ACCENT, true)
        label.letterSpacing = 0.1f
        card.addView(label)
        return card
    }

    private fun optionButton(text: String, selected: Boolean, onClick: Runnable): View {
        val b = tv(text, 13f, if (selected) MainActivity.CARD else MainActivity.TEXT, true)
        b.gravity = Gravity.CENTER
        b.setPadding(dp(10), dp(11), dp(10), dp(11))
        b.background = RippleDrawable(
            ColorStateList.valueOf(0x33FFFFFF),
            rounded(
                if (selected) MainActivity.ACCENT else MainActivity.SERVER_BG, 12,
                if (selected) MainActivity.ACCENT else MainActivity.BORDER, if (selected) 2 else 1
            ),
            null
        )
        b.isClickable = true
        b.isFocusable = true
        b.setOnClickListener { onClick.run() }
        return b
    }

    private fun weightLp(startMargin: Int, endMargin: Int): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        p.marginStart = dp(startMargin)
        p.marginEnd = dp(endMargin)
        return p
    }

    private fun buildThemeCard(): View {
        val card = sectionCard("ТЕМА")
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutParams = lpMatchWrap(dp(10), 0)
        row.addView(optionButton("Тёмная", Theme.dark) {
            Theme.setDark(this, true)
            rebuild()
        }, weightLp(0, 4))
        row.addView(optionButton("Светлая", !Theme.dark) {
            Theme.setDark(this, false)
            rebuild()
        }, weightLp(4, 0))
        card.addView(row)
        return card
    }

    private fun buildAccentCard(): View {
        val card = sectionCard("ЦВЕТОВАЯ ГАММА")
        val current = tv("Сейчас: " + Theme.label(Theme.accentKey), 13f, MainActivity.TEXT, true)
        current.setPadding(0, dp(8), 0, dp(2))
        card.addView(current)
        card.addView(swatchGrid(Theme.accentKey, false) { key ->
            Theme.setAccent(this, key)
            rebuild()
        })
        return card
    }

    private fun buildIconCard(): View {
        val card = sectionCard("ИКОНКА ПРИЛОЖЕНИЯ")

        val previewRow = LinearLayout(this)
        previewRow.orientation = LinearLayout.HORIZONTAL
        previewRow.gravity = Gravity.CENTER_VERTICAL
        previewRow.layoutParams = lpMatchWrap(dp(12), 0)

        val bgColor = if ("light" == Theme.iconBg) 0xFFF4F1FA.toInt() else 0xFF000000.toInt()
        val previewBox = LinearLayout(this)
        previewBox.gravity = Gravity.CENTER
        previewBox.background = rounded(bgColor, 20, MainActivity.BORDER, 1)
        val preview = ImageView(this)
        preview.setImageResource(R.drawable.ic_logo)
        preview.setColorFilter(Theme.colorOf(Theme.iconColorKey))
        previewBox.addView(preview, LinearLayout.LayoutParams(dp(54), dp(54)))
        previewRow.addView(previewBox, LinearLayout.LayoutParams(dp(80), dp(80)))

        val previewTexts = LinearLayout(this)
        previewTexts.orientation = LinearLayout.VERTICAL
        val ptLp = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        ptLp.marginStart = dp(14)
        previewTexts.layoutParams = ptLp
        previewTexts.addView(
            tv(
                "Лобстер на " + (if ("light" == Theme.iconBg) "светлом" else "тёмном") + " фоне",
                14f, MainActivity.TEXT, true
            )
        )
        previewTexts.addView(tv("Цвет: " + Theme.label(Theme.iconColorKey), 12f, MainActivity.MUTED, false))
        previewRow.addView(previewTexts)
        card.addView(previewRow)

        val bgLabel = tv("Фон иконки", 12f, MainActivity.MUTED, false)
        bgLabel.setPadding(0, dp(14), 0, 0)
        card.addView(bgLabel)

        val bgRow = LinearLayout(this)
        bgRow.orientation = LinearLayout.HORIZONTAL
        bgRow.layoutParams = lpMatchWrap(dp(8), 0)
        bgRow.addView(optionButton("Тёмный фон", "dark" == Theme.iconBg) { setIconBg("dark") },
            weightLp(0, 4))
        bgRow.addView(optionButton("Светлый фон", "light" == Theme.iconBg) { setIconBg("light") },
            weightLp(4, 0))
        card.addView(bgRow)

        val colorLabel = tv("Цвет лобстера на иконке", 12f, MainActivity.MUTED, false)
        colorLabel.setPadding(0, dp(14), 0, 0)
        card.addView(colorLabel)
        card.addView(swatchGrid(Theme.iconColorKey, true) { key ->
            Theme.setIconColor(this, key)
            rebuild()
            Toast.makeText(this, "Иконка обновлена", Toast.LENGTH_SHORT).show()
        })
        return card
    }

    private fun swatchGrid(
        selectedKey: String,
        iconPalette: Boolean,
        callback: (String) -> Unit
    ): View {
        val grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        grid.layoutParams = lpMatchWrap(dp(10), 0)
        val perRow = 6
        var row: LinearLayout? = null
        for (i in Theme.KEYS.indices) {
            if (i % perRow == 0) {
                row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.layoutParams = lpMatchWrap(0, dp(8))
                grid.addView(row)
            }
            val key = Theme.KEYS[i]
            val selected = key == selectedKey
            val color = Theme.colorOf(key)
            val sw = tv(if (selected) "✓" else "", 16f, 0xFF000000.toInt(), true)
            sw.gravity = Gravity.CENTER
            sw.background = rounded(
                color, 14,
                if (selected) MainActivity.TEXT else color,
                if (selected) 2 else 0
            )
            sw.isClickable = true
            sw.isFocusable = true
            sw.setOnClickListener { callback(key) }
            val lp = LinearLayout.LayoutParams(0, dp(42), 1f)
            lp.marginStart = dp(3)
            lp.marginEnd = dp(3)
            row!!.addView(sw, lp)
        }
        return grid
    }

    private fun setIconBg(bg: String) {
        Theme.setIconBg(this, bg)
        rebuild()
        Toast.makeText(this, "Иконка обновлена", Toast.LENGTH_SHORT).show()
    }
}
