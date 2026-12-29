package com.aqu4ek.aquabypass;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PopularFolderActivity extends Activity {

    public static final String EXTRA_FOLDER_ID = "folder_id";
    public static final String EXTRA_FOLDER_NAME = "folder_name";

    private static final int REQ_VPN = 201;

    private String folderId;
    private String folderName;

    private ScrollView scroll;
    private LinearLayout content;
    private EditText searchInput;
    private LinearLayout tabsContainer;
    private TextView footerText;
    private TextView loadButton;

    private final List<CatalogTab> allTabs = new ArrayList<>();
    private final Set<String> expandedTabs = new HashSet<>();
    private boolean loading = false;
    private boolean receiverRegistered = false;
    private String themeSignature;

    private MainActivity.PendingActivation pending;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String err = intent == null ? null : intent.getStringExtra(AquaVpnService.EXTRA_ERROR);
            if (err != null) Toast.makeText(PopularFolderActivity.this, "Ошибка VPN: " + err, Toast.LENGTH_LONG).show();
            renderTabs();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        folderId = getIntent().getStringExtra(EXTRA_FOLDER_ID);
        folderName = getIntent().getStringExtra(EXTRA_FOLDER_NAME);
        if (folderId == null) folderId = "games";
        if (folderName == null) folderName = "Популярные DNS";
        Theme.apply(this);
        themeSignature = Theme.signature();
        setContentView(buildRoot());
        showCached();
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(AquaVpnService.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, filter);
        }
        receiverRegistered = true;
        renderTabs();
        Catalog.autoRefreshIfNeeded(this, () -> {
            allTabs.clear();
            allTabs.addAll(Catalog.tabsFor(PopularFolderActivity.this, folderId));
            renderTabs();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!Theme.signature().equals(themeSignature)) {
            themeSignature = Theme.signature();
            Theme.apply(this);
            recreate();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (receiverRegistered) {
            try {
                unregisterReceiver(stateReceiver);
            } catch (Exception ignored) {
            }
            receiverRegistered = false;
        }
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

    private View buildRoot() {
        scroll = new ScrollView(this);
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

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titles.addView(tv(folderName, 21f, MainActivity.TEXT, true));
        titles.addView(tv("Нажми чтобы включить DNS. Зажми чтобы узнать о нем.",
            11f, MainActivity.MUTED, false));
        header.addView(titles);
        root.addView(header);

        searchInput = new EditText(this);
        searchInput.setHint("Поиск вкладок...");
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT);
        searchInput.setTextColor(MainActivity.TEXT);
        searchInput.setHintTextColor(MainActivity.MUTED);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        searchInput.setSingleLine(true);
        searchInput.setBackground(rounded(MainActivity.INPUT_BG, 13, MainActivity.INPUT_BORDER, 1));
        searchInput.setPadding(dp(14), dp(11), dp(14), dp(11));
        searchInput.setLayoutParams(lpMatchWrap(dp(14), 0));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderTabs();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        root.addView(searchInput);

        footerText = tv("", 12f, MainActivity.FOOTER_TEXT, false);
        footerText.setPadding(0, dp(10), 0, dp(4));
        root.addView(footerText);

        loadButton = tv("Загрузить список", 14f, MainActivity.ACCENT, true);
        loadButton.setGravity(Gravity.CENTER);
        loadButton.setPadding(dp(14), dp(13), dp(14), dp(13));
        loadButton.setBackground(new RippleDrawable(
            ColorStateList.valueOf(0x33B266FF),
            rounded(0xFF1A1230, 14, MainActivity.ACCENT_DARK, 1),
            null));
        loadButton.setClickable(true);
        loadButton.setFocusable(true);
        loadButton.setLayoutParams(lpMatchWrap(dp(10), 0));
        loadButton.setOnClickListener(v -> {
            if (Catalog.isManualRunning()) return;
            startDownload();
        });
        root.addView(loadButton);

        tabsContainer = new LinearLayout(this);
        tabsContainer.setOrientation(LinearLayout.VERTICAL);
        tabsContainer.setLayoutParams(lpMatchWrap(dp(6), 0));
        root.addView(tabsContainer);

        return scroll;
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        } catch (Exception ignored) {
        }
    }

    private void showCached() {
        if (Catalog.hasCache(this)) {
            allTabs.clear();
            allTabs.addAll(Catalog.tabsFor(this, folderId));
        }
        renderTabs();
    }

    private void refreshFooter() {
        boolean cached = Catalog.hasCache(this);
        footerText.setText(cached
            ? "Проверенные  ·  обновлено " + Catalog.formatTime(Catalog.cachedTime(this)) +
                "\n" + Catalog.UPDATE_NOTE
            : "Надо загрузить.  ·  Проверенные\n" + Catalog.UPDATE_NOTE);
        footerText.setLineSpacing(dp(2), 1f);
        loadButton.setVisibility(View.VISIBLE);
        if (!loading) {
            loadButton.setText(cached ? "Обновить DNS-сервера сейчас" : "Загрузить список");
        }
        searchInput.setVisibility(cached ? View.VISIBLE : View.GONE);
    }

    private void startDownload() {
        if (loading || Catalog.isManualRunning()) return;
        loading = true;
        hideKeyboard();
        final long before = Catalog.cachedTime(this);
        loadButton.setText("Обновление...");
        Catalog.refreshNow(this, () -> {
            loading = false;
            allTabs.clear();
            allTabs.addAll(Catalog.tabsFor(PopularFolderActivity.this, folderId));
            renderTabs();
            if (Catalog.cachedTime(PopularFolderActivity.this) > before) {
                Toast.makeText(PopularFolderActivity.this, "Список обновлён", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(PopularFolderActivity.this, "Не удалось обновить список", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void renderTabs() {
        if (tabsContainer == null) return;
        refreshFooter();
        tabsContainer.removeAllViews();

        if (!Catalog.hasCache(this)) {
            TextView placeholder = tv(
                "Сервера не хранятся в приложении. Нажми «Загрузить список», " +
                    "чтобы получить проверенные DNS из интернета.",
                13f, MainActivity.MUTED, false);
            placeholder.setLineSpacing(dp(2), 1f);
            placeholder.setPadding(dp(4), dp(14), dp(4), dp(14));
            tabsContainer.addView(placeholder);
            return;
        }

        String query = searchInput.getText() == null ? "" : searchInput.getText().toString();
        List<CatalogTab> filtered = Catalog.filter(allTabs, query);
        if (filtered.isEmpty()) {
            TextView empty = tv("Ничего не найдено.", 13f, MainActivity.MUTED, false);
            empty.setPadding(dp(4), dp(14), dp(4), dp(14));
            tabsContainer.addView(empty);
            return;
        }
        for (CatalogTab tab : filtered) {
            tabsContainer.addView(buildTabCard(tab));
        }
    }

    private View buildTabCard(final CatalogTab tab) {
        final boolean expanded = expandedTabs.contains(tab.id);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setLayoutParams(lpMatchWrap(0, dp(9)));
        card.setBackground(rounded(MainActivity.CARD, 15,
            expanded ? MainActivity.ACCENT : MainActivity.BORDER, expanded ? 2 : 1));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        left.addView(tv(tab.name, 15f, MainActivity.TEXT, true));
        if (tab.description != null && !tab.description.isEmpty()) {
            TextView desc = tv(tab.description, 12f, MainActivity.MUTED, false);
            desc.setPadding(0, dp(3), 0, 0);
            left.addView(desc);
        }
        header.addView(left);

        TextView arrow = tv(expanded ? "▾" : "▸", 18f, MainActivity.ACCENT, true);
        arrow.setPadding(dp(10), 0, 0, 0);
        header.addView(arrow);
        header.setOnClickListener(v -> {
            if (expanded) expandedTabs.remove(tab.id);
            else expandedTabs.add(tab.id);
            renderTabs();
        });
        card.addView(header);

        if (expanded) {
            for (final CatalogServer server : tab.servers) {
                final String fullId = MainActivity.catalogServerId(folderId, tab.id, server.id);
                String info = server.info == null ? "" : server.info.trim();
                if (info.isEmpty()) info = "Публичный DNS-сервер " + server.name + ".";
                card.addView(buildServerRow(fullId, server.name, server.primary,
                    server.secondary, info));
            }
        }
        return card;
    }

    private View buildServerRow(final String id, final String name, final String primary,
                                final String secondary, final String info) {
        final boolean active = AquaVpnService.isRunning() && id.equals(DnsStore.activeId(this));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(6), dp(10));
        row.setLayoutParams(lpMatchWrap(dp(9), 0));
        row.setBackground(new RippleDrawable(
            ColorStateList.valueOf(active ? 0x55B266FF : 0x22B266FF),
            rounded(active ? MainActivity.CARD_ACTIVE : MainActivity.SERVER_BG, 12,
                active ? MainActivity.ACCENT : MainActivity.BORDER, active ? 2 : 1),
            null));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onServerTap(id, name, primary, secondary));
        row.setOnLongClickListener(v -> {
            showServerInfoDialog(id, name, primary, secondary, info);
            return true;
        });

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        nameRow.addView(tv(name, 14f, active ? MainActivity.ACCENT : MainActivity.TEXT, true));
        if (active) {
            TextView badge = tv("АКТИВЕН", 9f, 0xFF120D1C, true);
            badge.setBackground(rounded(MainActivity.ACCENT, 6, 0, 0));
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMarginStart(dp(7));
            nameRow.addView(badge, blp);
        }
        left.addView(nameRow);

        String addr = primary + (secondary != null && !secondary.isEmpty() ? "  ·  " + secondary : "");
        TextView addrView = tv(addr, 12f, active ? MainActivity.ACCENT : MainActivity.MUTED, false);
        addrView.setPadding(0, dp(2), 0, 0);
        left.addView(addrView);
        row.addView(left);

        TextView indicator = tv(active ? "✓" : "›", 19f, active ? MainActivity.ACCENT : MainActivity.MUTED, false);
        indicator.setGravity(Gravity.CENTER);
        indicator.setPadding(dp(10), 0, dp(8), 0);
        row.addView(indicator);
        return row;
    }

    private void onServerTap(String id, String name, String primary, String secondary) {
        String activeId = DnsStore.activeId(this);
        if (AquaVpnService.isRunning() && id.equals(activeId)) {
            stopDns();
            return;
        }
        MainActivity.PendingActivation p = new MainActivity.PendingActivation(id, name, primary, secondary);
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) {
            pending = p;
            startActivityForResult(prepare, REQ_VPN);
        } else {
            startDns(p);
        }
    }

    private void startDns(MainActivity.PendingActivation p) {
        Intent intent = new Intent(this, AquaVpnService.class);
        intent.setAction(AquaVpnService.ACTION_START);
        intent.putExtra(AquaVpnService.EXTRA_ID, p.id);
        intent.putExtra(AquaVpnService.EXTRA_NAME, p.name);
        intent.putExtra(AquaVpnService.EXTRA_PRIMARY, p.primary);
        intent.putExtra(AquaVpnService.EXTRA_SECONDARY, p.secondary == null ? "" : p.secondary);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
            else startService(intent);
            Toast.makeText(this, "Включаю DNS: " + p.name, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось запустить VPN: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void stopDns() {
        try {
            startService(new Intent(this, AquaVpnService.class).setAction(AquaVpnService.ACTION_STOP));
            Toast.makeText(this, "DNS возвращён к настройкам сети", Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VPN) {
            MainActivity.PendingActivation p = pending;
            pending = null;
            if (resultCode == RESULT_OK && p != null) startDns(p);
            else Toast.makeText(this, "Разрешение на VPN не выдано", Toast.LENGTH_SHORT).show();
        }
    }

    private void showServerInfoDialog(final String id, String name, String primary,
                                      String secondary, String info) {
        final boolean active = AquaVpnService.isRunning() && id.equals(DnsStore.activeId(this));
        StringBuilder msg = new StringBuilder();
        msg.append(info);
        msg.append("\n\nАдреса: ").append(primary);
        if (secondary != null && !secondary.isEmpty()) msg.append(" · ").append(secondary);
        msg.append("\n\nНажми «Включить», чтобы использовать этот DNS.");
        new AlertDialog.Builder(this)
            .setTitle(name)
            .setMessage(msg.toString())
            .setPositiveButton(active ? "Отключить" : "Включить", (d, w) ->
                onServerTap(id, name, primary, secondary))
            .setNegativeButton("Закрыть", null)
            .show();
    }
}
