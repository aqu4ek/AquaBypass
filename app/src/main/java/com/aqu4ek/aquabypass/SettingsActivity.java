package com.aqu4ek.aquabypass;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {

    private String appliedIconBg;
    private String appliedIconColor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.apply(this);
        appliedIconBg = Theme.iconBg;
        appliedIconColor = Theme.iconColorKey;
        rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Theme.applyColors();
        rebuild();
    }

    private void rebuild() {
        int y = 0;
        if (getCurrentFocus() != null || findViewById(android.R.id.content) instanceof ScrollView) {
            // keep scroll position if possible
        }
        setContentView(buildRoot());
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int fill, int radiusDp, int strokeColor, int strokeWidthDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(radiusDp));
        d.setColor(fill);
        if (strokeWidthDp > 0) d.setStroke(dp(strokeWidthDp), strokeColor);
        return d;
    }

    private TextView tv(String text, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private LinearLayout.LayoutParams lpMatchWrap(int topMargin, int bottomMargin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = topMargin;
        p.bottomMargin = bottomMargin;
        return p;
    }

    private boolean isIconChanged() {
        return !(Theme.iconBg.equals(appliedIconBg) && Theme.iconColorKey.equals(appliedIconColor));
    }

    private void restartApp() {
        Theme.applyIcon(this);
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
            }
        } catch (Exception ignored) {
        }
        finishAffinity();
    }

    private View buildRestartBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(12), dp(16), dp(12));
        bar.setBackground(rounded(MainActivity.CARD, 16, MainActivity.ACCENT, 1));

        TextView msg = tv("Для применения иконки нужен перезапуск", 12f, MainActivity.TEXT, true);
        msg.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(msg);

        TextView restart = tv("Перезапустить", 13f, MainActivity.CARD, true);
        restart.setGravity(Gravity.CENTER);
        restart.setPadding(dp(12), dp(9), dp(12), dp(9));
        restart.setBackground(new RippleDrawable(
            ColorStateList.valueOf(0x44FFFFFF),
            rounded(MainActivity.ACCENT, 12, MainActivity.ACCENT, 0),
            null));
        restart.setClickable(true);
        restart.setFocusable(true);
        restart.setOnClickListener(v -> restartApp());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMarginStart(dp(10));
        bar.addView(restart, rlp);

        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.setMargins(dp(14), dp(8), dp(14), dp(14));
        bar.setLayoutParams(barLp);
        return bar;
    }

    private View buildRoot() {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setBackgroundColor(MainActivity.BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(MainActivity.BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(16), dp(18), dp(28));
        scroll.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = tv("‹", 30f, MainActivity.ACCENT, true);
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(4), 0, dp(14), dp(6));
        back.setClickable(true);
        back.setOnClickListener(v -> finish());
        header.addView(back);
        header.addView(tv("Настройки", 22f, MainActivity.TEXT, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        root.addView(buildThemeCard());
        root.addView(buildAccentCard());
        root.addView(buildIconCard());

        scroll.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        wrapper.addView(scroll);
        if (isIconChanged()) {
            wrapper.addView(buildRestartBar());
        }
        return wrapper;
    }

    private LinearLayout sectionCard(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.setBackground(rounded(MainActivity.CARD, 16, MainActivity.BORDER, 1));
        card.setLayoutParams(lpMatchWrap(dp(14), 0));
        TextView label = tv(title, 11f, MainActivity.ACCENT, true);
        label.setLetterSpacing(0.1f);
        card.addView(label);
        return card;
    }

    private View optionButton(String text, boolean selected, Runnable onClick) {
        TextView b = tv(text, 13f, selected ? MainActivity.CARD : MainActivity.TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(10), dp(11), dp(10), dp(11));
        b.setBackground(new RippleDrawable(
            ColorStateList.valueOf(0x33FFFFFF),
            rounded(selected ? MainActivity.ACCENT : MainActivity.SERVER_BG, 12,
                selected ? MainActivity.ACCENT : MainActivity.BORDER, selected ? 2 : 1),
            null));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private LinearLayout.LayoutParams weightLp(int startMargin, int endMargin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.setMarginStart(dp(startMargin));
        p.setMarginEnd(dp(endMargin));
        return p;
    }

    private View buildThemeCard() {
        LinearLayout card = sectionCard("ТЕМА");
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(lpMatchWrap(dp(10), 0));
        row.addView(optionButton("Тёмная", Theme.dark, () -> {
            Theme.setDark(this, true);
            rebuild();
        }), weightLp(0, 4));
        row.addView(optionButton("Светлая", !Theme.dark, () -> {
            Theme.setDark(this, false);
            rebuild();
        }), weightLp(4, 0));
        card.addView(row);
        return card;
    }

    private View buildAccentCard() {
        LinearLayout card = sectionCard("ЦВЕТОВАЯ ГАММА");
        TextView current = tv("Сейчас: " + Theme.label(Theme.accentKey), 13f, MainActivity.TEXT, true);
        current.setPadding(0, dp(8), 0, dp(2));
        card.addView(current);
        card.addView(swatchGrid(Theme.accentKey, false, key -> {
            Theme.setAccent(this, key);
            rebuild();
        }));
        return card;
    }

    private View buildIconCard() {
        LinearLayout card = sectionCard("ИКОНКА ПРИЛОЖЕНИЯ");

        LinearLayout previewRow = new LinearLayout(this);
        previewRow.setOrientation(LinearLayout.HORIZONTAL);
        previewRow.setGravity(Gravity.CENTER_VERTICAL);
        previewRow.setLayoutParams(lpMatchWrap(dp(12), 0));

        int bgColor = "light".equals(Theme.iconBg) ? 0xFFF4F1FA : 0xFF000000;
        LinearLayout previewBox = new LinearLayout(this);
        previewBox.setGravity(Gravity.CENTER);
        previewBox.setBackground(rounded(bgColor, 20, MainActivity.BORDER, 1));
        ImageView preview = new ImageView(this);
        preview.setImageResource(R.drawable.ic_logo);
        preview.setColorFilter(Theme.colorOf(Theme.iconColorKey));
        previewBox.addView(preview, new LinearLayout.LayoutParams(dp(54), dp(54)));
        previewRow.addView(previewBox, new LinearLayout.LayoutParams(dp(80), dp(80)));

        LinearLayout previewTexts = new LinearLayout(this);
        previewTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ptLp.setMarginStart(dp(14));
        previewTexts.setLayoutParams(ptLp);
        previewTexts.addView(tv("Лобстер на " + ("light".equals(Theme.iconBg) ? "светлом" : "тёмном") + " фоне",
            14f, MainActivity.TEXT, true));
        previewTexts.addView(tv("Цвет: " + Theme.label(Theme.iconColorKey), 12f, MainActivity.MUTED, false));
        previewRow.addView(previewTexts);
        card.addView(previewRow);

        TextView bgLabel = tv("Фон иконки", 12f, MainActivity.MUTED, false);
        bgLabel.setPadding(0, dp(14), 0, 0);
        card.addView(bgLabel);

        LinearLayout bgRow = new LinearLayout(this);
        bgRow.setOrientation(LinearLayout.HORIZONTAL);
        bgRow.setLayoutParams(lpMatchWrap(dp(8), 0));
        bgRow.addView(optionButton("Тёмный фон", "dark".equals(Theme.iconBg), () -> setIconBg("dark")),
            weightLp(0, 4));
        bgRow.addView(optionButton("Светлый фон", "light".equals(Theme.iconBg), () -> setIconBg("light")),
            weightLp(4, 0));
        card.addView(bgRow);

        TextView colorLabel = tv("Цвет лобстера на иконке", 12f, MainActivity.MUTED, false);
        colorLabel.setPadding(0, dp(14), 0, 0);
        card.addView(colorLabel);
        card.addView(swatchGrid(Theme.iconColorKey, true, key -> {
            Theme.setIconColor(this, key);
            rebuild();
            Toast.makeText(this, "Иконка обновлена", Toast.LENGTH_SHORT).show();
        }));
        return card;
    }

    private interface OnColor {
        void onPick(String key);
    }

    private View swatchGrid(String selectedKey, boolean iconPalette, OnColor callback) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutParams(lpMatchWrap(dp(10), 0));
        int perRow = 6;
        LinearLayout row = null;
        for (int i = 0; i < Theme.KEYS.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutParams(lpMatchWrap(0, dp(8)));
                grid.addView(row);
            }
            final String key = Theme.KEYS[i];
            boolean selected = key.equals(selectedKey);
            int color = Theme.colorOf(key);
            TextView sw = tv(selected ? "✓" : "", 16f, 0xFF000000, true);
            sw.setGravity(Gravity.CENTER);
            sw.setBackground(rounded(color, 14, selected ? MainActivity.TEXT : color, selected ? 2 : 0));
            sw.setClickable(true);
            sw.setFocusable(true);
            sw.setOnClickListener(v -> callback.onPick(key));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, dp(42), 1f);
            lp.setMarginStart(dp(3));
            lp.setMarginEnd(dp(3));
            row.addView(sw, lp);
        }
        return grid;
    }

    private void setIconBg(String bg) {
        Theme.setIconBg(this, bg);
        rebuild();
        Toast.makeText(this, "Иконка обновлена", Toast.LENGTH_SHORT).show();
    }
}
