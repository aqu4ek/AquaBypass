package com.aqu4ek.aquabypass;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    private static final int REQ_VPN = 101;
    private static final int REQ_NOTIFICATIONS = 102;
    private static final int TAB_PERSONAL = 0;
    private static final int TAB_POPULAR = 1;

    // Dynamic palette (set by Theme.apply)
    static int BG;
    static int CARD;
    static int CARD2;
    static int SERVER_BG;
    static int CARD_ACTIVE;
    static int BORDER;
    static int ACCENT;
    static int ACCENT_DARK;
    static int TEXT;
    static int MUTED;
    static int FOOTER_TEXT;
    static int DANGER;
    static int INPUT_BG;
    static int INPUT_BORDER;

    private String themeSignature;

    static class PendingActivation {
        final String id;
        final String name;
        final String primary;
        final String secondary;

        PendingActivation(String id, String name, String primary, String secondary) {
            this.id = id;
            this.name = name;
            this.primary = primary;
            this.secondary = secondary;
        }
    }

    private ScrollView scroll;
    private LinearLayout statusCard;
    private TextView statusTitle;
    private TextView statusDetails;
    private TextView statusHint;
    private TextView tabPersonal;
    private TextView tabPopular;
    private LinearLayout content;

    private int currentTab = TAB_PERSONAL;
    private List<PersonalFolder> folders = new ArrayList<>();
    private final Set<String> expandedFolders = new HashSet<>();
    private final Set<String> expandedTabs = new HashSet<>();

    private PendingActivation pending;
    private boolean receiverRegistered = false;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String err = intent == null ? null : intent.getStringExtra(AquaVpnService.EXTRA_ERROR);
            if (err != null) Toast.makeText(MainActivity.this, "Ошибка VPN: " + err, Toast.LENGTH_LONG).show();
            refresh();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.apply(this);
        themeSignature = Theme.signature();
        setContentView(buildRoot());
        maybeRequestNotificationPermission();
        CatalogScheduler.schedule(this);
        refresh();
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
        refresh();
        Catalog.autoRefreshIfNeeded(this, this::refresh);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!Theme.signature().equals(themeSignature)) {
            themeSignature = Theme.signature();
            Theme.apply(this);
            recreate();
            return;
        }
        refresh();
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

    private void maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        }
    }

    // ---------- UI helpers ----------

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    GradientDrawable rounded(int fill, int radiusDp, int strokeColor, int strokeWidthDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(radiusDp));
        d.setColor(fill);
        if (strokeWidthDp > 0) d.setStroke(dp(strokeWidthDp), strokeColor);
        return d;
    }

    TextView tv(String text, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    LinearLayout.LayoutParams lpMatchWrap(int topMargin, int bottomMargin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = topMargin;
        p.bottomMargin = bottomMargin;
        return p;
    }

    private View buildRoot() {
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(28));
        scroll.addView(root);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo);
        logo.setColorFilter(ACCENT);
        header.addView(logo, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titlesLp.setMarginStart(dp(12));
        titles.setLayoutParams(titlesLp);
        titles.addView(tv("AquaBypass", 23f, TEXT, true));
        titles.addView(tv("Переключатель DNS в один клик", 12f, MUTED, false));
        header.addView(titles);

        TextView gear = tv("⚙", 22f, ACCENT, true);
        gear.setGravity(Gravity.CENTER);
        gear.setPadding(dp(10), dp(4), dp(2), dp(4));
        gear.setClickable(true);
        gear.setFocusable(true);
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(gear);
        root.addView(header);

        // Status card
        statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.VERTICAL);
        statusCard.setPadding(dp(16), dp(13), dp(16), dp(13));
        statusCard.setLayoutParams(lpMatchWrap(dp(16), 0));
        TextView label = tv("СТАТУС", 10f, ACCENT, true);
        label.setLetterSpacing(0.12f);
        statusCard.addView(label);
        statusTitle = tv("", 17f, TEXT, true);
        statusTitle.setPadding(0, dp(5), 0, 0);
        statusCard.addView(statusTitle);
        statusDetails = tv("", 12f, MUTED, false);
        statusDetails.setPadding(0, dp(3), 0, 0);
        statusCard.addView(statusDetails);
        statusHint = tv("", 11f, MUTED, false);
        statusHint.setPadding(0, dp(7), 0, 0);
        statusCard.addView(statusHint);
        root.addView(statusCard);

        // Main tabs
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setLayoutParams(lpMatchWrap(dp(14), 4));

        tabPersonal = tv("Персональный DNS", 13f, TEXT, true);
        tabPersonal.setGravity(Gravity.CENTER);
        tabPersonal.setPadding(dp(6), dp(11), dp(6), dp(11));
        tabPersonal.setClickable(true);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pLp.setMarginEnd(dp(5));
        tabPersonal.setLayoutParams(pLp);
        tabPersonal.setOnClickListener(v -> switchTab(TAB_PERSONAL));
        tabRow.addView(tabPersonal);

        tabPopular = tv("Популярные DNS", 13f, TEXT, true);
        tabPopular.setGravity(Gravity.CENTER);
        tabPopular.setPadding(dp(6), dp(11), dp(6), dp(11));
        tabPopular.setClickable(true);
        LinearLayout.LayoutParams popLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        popLp.setMarginStart(dp(5));
        tabPopular.setLayoutParams(popLp);
        tabPopular.setOnClickListener(v -> switchTab(TAB_POPULAR));
        tabRow.addView(tabPopular);
        root.addView(tabRow);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutParams(lpMatchWrap(dp(10), 0));
        root.addView(content);

        return scroll;
    }

    private void switchTab(int tab) {
        if (currentTab == tab) return;
        currentTab = tab;
        scroll.scrollTo(0, 0);
        updateTabStyles();
        rebuildContent();
    }

    private void updateTabStyles() {
        styleTab(tabPersonal, currentTab == TAB_PERSONAL);
        styleTab(tabPopular, currentTab == TAB_POPULAR);
    }

    private void styleTab(TextView tv, boolean selected) {
        tv.setBackground(rounded(selected ? ACCENT_DARK : CARD, 14,
            selected ? ACCENT : BORDER, selected ? 2 : 1));
        tv.setTextColor(selected ? TEXT : MUTED);
    }

    private void refresh() {
        folders = PersonalStore.load(this);
        updateStatus();
        updateTabStyles();
        rebuildContent();
    }

    private void updateStatus() {
        String activeId = DnsStore.activeId(this);
        if (!AquaVpnService.isRunning() && activeId != null) {
            DnsStore.setActiveId(this, null);
            activeId = null;
        }
        String activeName = null;
        String activePrimary = null;
        String activeSecondary = null;
        if (activeId != null) {
            for (PersonalFolder f : folders) {
                for (PersonalTab t : f.tabs) {
                    for (PersonalServer s : t.servers) {
                        if (s.id.equals(activeId)) {
                            activeName = s.name;
                            activePrimary = s.primary;
                            activeSecondary = s.secondary;
                        }
                    }
                }
            }
            if (activeName == null) {
                // Catalog server is active; find its name from cached catalog if possible.
                for (CatalogFolderInfo fi : Catalog.FOLDERS) {
                    List<CatalogTab> tabs = Catalog.tabsFor(this, fi.id);
                    for (CatalogTab t : tabs) {
                        for (CatalogServer s : t.servers) {
                            if (catalogServerId(fi.id, t.id, s.id).equals(activeId)) {
                                activeName = s.name;
                                activePrimary = s.primary;
                                activeSecondary = s.secondary;
                            }
                        }
                    }
                }
            }
        }
        if (activeId != null && AquaVpnService.isRunning()) {
            statusCard.setBackground(rounded(CARD_ACTIVE, 16, ACCENT, 2));
            statusTitle.setText("Активен: " + (activeName != null ? activeName : "DNS"));
            String addr = activePrimary != null
                ? "DNS: " + activePrimary + (activeSecondary != null ? "  ·  " + activeSecondary : "")
                : "DNS изменён";
            statusDetails.setText(addr);
            statusHint.setText("Нажми на активный сервер ещё раз, чтобы отключить.");
        } else {
            statusCard.setBackground(rounded(CARD, 16, BORDER, 1));
            statusTitle.setText("DNS не изменён");
            statusDetails.setText("Используется DNS-сервер вашей сети");
            statusHint.setText("Нажми на любой сервер, чтобы включить его в один клик.");
        }
    }

    static String catalogServerId(String folderId, String tabId, String serverId) {
        return "cat_" + folderId + "_" + tabId + "_" + serverId;
    }

    private void rebuildContent() {
        final int y = scroll.getScrollY();
        content.removeAllViews();
        if (currentTab == TAB_PERSONAL) buildPersonalContent();
        else buildPopularContent();
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    // ---------- Personal DNS tab ----------

    private void buildPersonalContent() {
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setLayoutParams(lpMatchWrap(0, dp(6)));

        TextView addFolder = outlinedButton("＋ Папка");
        addFolder.setOnClickListener(v -> showAddFolderDialog());
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topRow.addView(addFolder, btnLp);

        TextView hint = tv("Твои папки и вкладки с DNS", 12f, MUTED, false);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hintLp.setMarginStart(dp(12));
        hint.setGravity(Gravity.END);
        topRow.addView(hint, hintLp);
        content.addView(topRow);

        if (folders.isEmpty()) {
            TextView empty = tv("Пока нет папок. Нажми «＋ Папка», чтобы создать первую.", 13f, MUTED, false);
            empty.setPadding(dp(4), dp(14), dp(4), dp(14));
            content.addView(empty);
            return;
        }

        for (PersonalFolder folder : folders) {
            content.addView(buildFolderCard(folder));
        }
    }

    private View buildFolderCard(final PersonalFolder folder) {
        final boolean expanded = expandedFolders.contains(folder.id);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.setBackground(rounded(CARD, 16, expanded ? ACCENT : BORDER, expanded ? 2 : 1));
        card.setLayoutParams(lpMatchWrap(0, dp(10)));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        left.addView(tv(folder.name, 17f, TEXT, true));
        TextView summary = tv(summarizeTabs(folder.tabs), 12f, MUTED, false);
        summary.setSingleLine(true);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        summary.setPadding(0, dp(3), 0, 0);
        left.addView(summary);
        header.addView(left);

        TextView arrow = tv(expanded ? "▾" : "▸", 19f, ACCENT, true);
        arrow.setPadding(dp(10), 0, 0, 0);
        header.addView(arrow);

        header.setOnClickListener(v -> {
            if (expanded) expandedFolders.remove(folder.id);
            else expandedFolders.add(folder.id);
            rebuildContent();
        });
        header.setOnLongClickListener(v -> {
            showFolderMenu(folder);
            return true;
        });
        card.addView(header);

        if (expanded) {
            for (PersonalTab tab : folder.tabs) {
                card.addView(buildPersonalTabView(folder, tab));
            }
            TextView addTab = outlinedButton("＋ Вкладка");
            LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            atLp.topMargin = dp(10);
            addTab.setLayoutParams(atLp);
            addTab.setOnClickListener(v -> showAddTabDialog(folder));
            card.addView(addTab);
        }
        return card;
    }

    private View buildPersonalTabView(final PersonalFolder folder, final PersonalTab tab) {
        final boolean expanded = expandedTabs.contains(tab.id);
        LinearLayout tabCard = new LinearLayout(this);
        tabCard.setOrientation(LinearLayout.VERTICAL);
        tabCard.setPadding(dp(12), dp(11), dp(12), dp(11));
        tabCard.setBackground(rounded(CARD2, 13, expanded ? BORDER : 0xFF2A1E40, 1));
        tabCard.setLayoutParams(lpMatchWrap(dp(10), 0));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        left.addView(tv(tab.name, 15f, TEXT, true));
        if (!tab.description.isEmpty()) {
            TextView desc = tv(tab.description, 12f, MUTED, false);
            desc.setPadding(0, dp(2), 0, 0);
            left.addView(desc);
        }
        header.addView(left);

        TextView delete = tv("✕", 15f, DANGER, true);
        delete.setPadding(dp(10), dp(4), dp(4), dp(4));
        delete.setClickable(true);
        delete.setOnClickListener(v -> confirmDeleteTab(folder, tab));
        header.addView(delete);
        header.setOnClickListener(v -> {
            if (expanded) expandedTabs.remove(tab.id);
            else expandedTabs.add(tab.id);
            rebuildContent();
        });
        tabCard.addView(header);

        if (expanded) {
            if (tab.servers.isEmpty()) {
                TextView empty = tv("Нет DNS-серверов — добавь первый.", 12f, MUTED, false);
                empty.setPadding(0, dp(10), 0, 0);
                tabCard.addView(empty);
            } else {
                for (final PersonalServer server : tab.servers) {
                    tabCard.addView(buildServerRow(
                        server.id, server.name, server.primary, server.secondary, server.info,
                        true, () -> confirmDeleteServer(tab, server)));
                }
            }
            TextView addDns = outlinedButton("＋ Добавить DNS");
            LinearLayout.LayoutParams adLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            adLp.topMargin = dp(10);
            addDns.setLayoutParams(adLp);
            addDns.setOnClickListener(v -> showAddServerDialog(folder, tab));
            tabCard.addView(addDns);
        }
        return tabCard;
    }

    private View buildServerRow(final String id, final String name, final String primary,
                                final String secondary, final String info,
                                boolean deletable, final Runnable onDelete) {
        final boolean active = AquaVpnService.isRunning() && id.equals(DnsStore.activeId(this));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(6), dp(10));
        row.setLayoutParams(lpMatchWrap(dp(9), 0));
        row.setBackground(new RippleDrawable(
            ColorStateList.valueOf(active ? 0x55B266FF : 0x22B266FF),
            rounded(active ? CARD_ACTIVE : SERVER_BG, 12, active ? ACCENT : BORDER, active ? 2 : 1),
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
        nameRow.addView(tv(name, 14f, active ? ACCENT : TEXT, true));
        if (active) {
            TextView badge = tv("АКТИВЕН", 9f, 0xFF120D1C, true);
            badge.setBackground(rounded(ACCENT, 6, 0, 0));
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMarginStart(dp(7));
            nameRow.addView(badge, blp);
        }
        left.addView(nameRow);

        String addr = primary + (secondary != null && !secondary.isEmpty() ? "  ·  " + secondary : "");
        TextView addrView = tv(addr, 12f, active ? ACCENT : MUTED, false);
        addrView.setPadding(0, dp(2), 0, 0);
        left.addView(addrView);
        row.addView(left);

        if (deletable) {
            TextView del = tv("✕", 15f, DANGER, true);
            del.setGravity(Gravity.CENTER);
            del.setPadding(dp(10), dp(8), dp(6), dp(8));
            del.setClickable(true);
            del.setOnClickListener(v -> {
                if (onDelete != null) onDelete.run();
            });
            row.addView(del);
        } else {
            TextView indicator = tv(active ? "✓" : "›", 19f, active ? ACCENT : MUTED, false);
            indicator.setGravity(Gravity.CENTER);
            indicator.setPadding(dp(10), 0, dp(8), 0);
            row.addView(indicator);
        }
        return row;
    }

    private String summarizeTabs(List<PersonalTab> tabs) {
        if (tabs.isEmpty()) return "Пусто — нажми «＋ Вкладка»";
        if (tabs.size() == 1) return shortenName(tabs.get(0).name);
        String first = shortenName(tabs.get(0).name);
        String second = shortenName(tabs.get(1).name);
        if (tabs.size() == 2) return first + ", " + second;
        return first + ", " + second + " и " + (tabs.size() - 2) + " др.";
    }

    private static String shortenName(String name) {
        if (name.length() <= 18) return name;
        return name.substring(0, 17) + "…";
    }

    private TextView outlinedButton(String text) {
        TextView b = tv(text, 13f, ACCENT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setBackground(new RippleDrawable(
            ColorStateList.valueOf(0x33B266FF),
            rounded(0xFF1A1230, 12, ACCENT_DARK, 1),
            null));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    // ---------- Popular DNS tab ----------

    private void buildPopularContent() {
        TextView intro = tv(
            "Готовые подборки проверенных DNS. Сервера не хранятся в приложении — " +
                "открой папку и загрузи список из интернета.",
            12f, MUTED, false);
        intro.setLineSpacing(dp(2), 1f);
        intro.setPadding(dp(2), 0, dp(2), dp(6));
        content.addView(intro);

        final boolean running = Catalog.isManualRunning();
        TextView refreshBtn = tv(running ? "Обновление..." : "Обновить DNS-сервера сейчас", 13f, ACCENT, true);
        refreshBtn.setGravity(Gravity.CENTER);
        refreshBtn.setPadding(dp(14), dp(11), dp(14), dp(11));
        refreshBtn.setBackground(new RippleDrawable(
            ColorStateList.valueOf(0x33B266FF),
            rounded(0xFF1A1230, 12, ACCENT_DARK, 1),
            null));
        refreshBtn.setClickable(true);
        refreshBtn.setFocusable(true);
        refreshBtn.setLayoutParams(lpMatchWrap(0, dp(8)));
        refreshBtn.setOnClickListener(v -> {
            if (Catalog.isManualRunning()) return;
            Catalog.refreshNow(this, () -> refresh());
            refresh();
        });
        content.addView(refreshBtn);

        boolean cached = Catalog.hasCache(this);
        String footerText = (cached
            ? Catalog.formatTime(Catalog.cachedTime(this)) + "  |  Проверенные"
            : "Надо загрузить.  |  Проверенные") + "\n" + Catalog.UPDATE_NOTE;

        for (final CatalogFolderInfo info : Catalog.FOLDERS) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(15), dp(13), dp(15), dp(13));
            card.setLayoutParams(lpMatchWrap(0, dp(9)));
            card.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x22B266FF),
                rounded(CARD, 15, BORDER, 1),
                null));
            card.setClickable(true);
            card.setFocusable(true);

            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.addView(tv(info.name, 16f, TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            titleRow.addView(tv("›", 20f, ACCENT, false));
            card.addView(titleRow);

            TextView desc = tv(info.description, 12f, MUTED, false);
            desc.setPadding(0, dp(3), 0, 0);
            card.addView(desc);

            TextView footer = tv(footerText, 11f, FOOTER_TEXT, false);
            footer.setPadding(0, dp(7), 0, 0);
            card.addView(footer);

            card.setOnClickListener(v -> {
                Intent i = new Intent(this, PopularFolderActivity.class);
                i.putExtra(PopularFolderActivity.EXTRA_FOLDER_ID, info.id);
                i.putExtra(PopularFolderActivity.EXTRA_FOLDER_NAME, info.name);
                startActivity(i);
            });
            content.addView(card);
        }
    }

    // ---------- Activation ----------

    private void onServerTap(String id, String name, String primary, String secondary) {
        String activeId = DnsStore.activeId(this);
        if (AquaVpnService.isRunning() && id.equals(activeId)) {
            stopDns();
            return;
        }
        PendingActivation p = new PendingActivation(id, name, primary, secondary);
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) {
            pending = p;
            startActivityForResult(prepare, REQ_VPN);
        } else {
            startDns(p);
        }
    }

    private void startDns(PendingActivation p) {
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
            PendingActivation p = pending;
            pending = null;
            if (resultCode == RESULT_OK && p != null) startDns(p);
            else Toast.makeText(this, "Разрешение на VPN не выдано", Toast.LENGTH_SHORT).show();
        }
    }

    private void showServerInfoDialog(final String id, String name, String primary,
                                      String secondary, String info) {
        final boolean active = AquaVpnService.isRunning() && id.equals(DnsStore.activeId(this));
        StringBuilder msg = new StringBuilder();
        if (info != null && !info.trim().isEmpty()) {
            msg.append(info.trim());
        } else {
            msg.append("Публичный DNS-сервер ").append(name).append(".");
        }
        msg.append("\n\nАдреса: ").append(primary);
        if (secondary != null && !secondary.isEmpty()) msg.append(" · ").append(secondary);
        msg.append("\n\nНажми «Включить», чтобы использовать этот DNS.");
        new AlertDialog.Builder(this)
            .setTitle(name)
            .setMessage(msg.toString())
            .setPositiveButton(active ? "Отключить" : "Включить", (d, w) -> onServerTap(id, name, primary, secondary))
            .setNegativeButton("Закрыть", null)
            .show();
    }

    // ---------- Personal dialogs ----------

    private interface OnText {
        void onText(String value);
    }

    private EditText makeInput(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setTextColor(TEXT);
        et.setHintTextColor(MUTED);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        et.setSingleLine(true);
        et.setBackground(rounded(INPUT_BG, 12, INPUT_BORDER, 1));
        et.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(9);
        et.setLayoutParams(lp);
        return et;
    }

    private void showAddFolderDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), dp(4));
        final EditText nameInput = makeInput("Название папки (например, Игры)");
        box.addView(nameInput);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Новая папка")
            .setView(box)
            .setPositiveButton("Создать", null)
            .setNegativeButton("Отмена", null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                nameInput.setError("Введите название");
                return;
            }
            PersonalFolder folder = new PersonalFolder(PersonalStore.newId("f"), name);
            folders.add(folder);
            PersonalStore.save(this, folders);
            expandedFolders.add(folder.id);
            dialog.dismiss();
            refresh();
        }));
        dialog.show();
    }

    private void showFolderMenu(final PersonalFolder folder) {
        new AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setItems(new String[]{"Переименовать", "Удалить папку"}, (d, which) -> {
                if (which == 0) showRenameFolderDialog(folder);
                else confirmDeleteFolder(folder);
            })
            .show();
    }

    private void showRenameFolderDialog(final PersonalFolder folder) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), dp(4));
        final EditText input = makeInput("Название папки");
        input.setText(folder.name);
        box.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Переименовать папку")
            .setView(box)
            .setPositiveButton("Сохранить", null)
            .setNegativeButton("Отмена", null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                input.setError("Введите название");
                return;
            }
            folder.name = name;
            PersonalStore.save(this, folders);
            dialog.dismiss();
            refresh();
        }));
        dialog.show();
    }

    private void confirmDeleteFolder(final PersonalFolder folder) {
        new AlertDialog.Builder(this)
            .setTitle("Удалить папку?")
            .setMessage("Папка «" + folder.name + "» и все её вкладки с DNS будут удалены.")
            .setPositiveButton("Удалить", (d, w) -> {
                String activeId = DnsStore.activeId(this);
                if (AquaVpnService.isRunning() && isPersonalServerInFolder(folder, activeId)) stopDns();
                folders.remove(folder);
                expandedFolders.remove(folder.id);
                PersonalStore.save(this, folders);
                refresh();
            })
            .setNegativeButton("Отмена", null)
            .show();
    }

    private boolean isPersonalServerInFolder(PersonalFolder folder, String serverId) {
        if (serverId == null) return false;
        for (PersonalTab t : folder.tabs) {
            for (PersonalServer s : t.servers) {
                if (s.id.equals(serverId)) return true;
            }
        }
        return false;
    }

    private void showAddTabDialog(final PersonalFolder folder) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), dp(4));
        final EditText nameInput = makeInput("Название вкладки (например, Brawl Stars)");
        final EditText descInput = makeInput("Описание (необязательно)");
        box.addView(nameInput);
        box.addView(descInput);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Новая вкладка")
            .setView(box)
            .setPositiveButton("Создать", null)
            .setNegativeButton("Отмена", null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = nameInput.getText().toString().trim();
            String desc = descInput.getText().toString().trim();
            if (name.isEmpty()) {
                nameInput.setError("Введите название");
                return;
            }
            PersonalTab tab = new PersonalTab(PersonalStore.newId("t"), name, desc);
            folder.tabs.add(tab);
            PersonalStore.save(this, folders);
            expandedFolders.add(folder.id);
            dialog.dismiss();
            refresh();
        }));
        dialog.show();
    }

    private void confirmDeleteTab(final PersonalFolder folder, final PersonalTab tab) {
        new AlertDialog.Builder(this)
            .setTitle("Удалить вкладку?")
            .setMessage("Вкладка «" + tab.name + "» и её DNS-серверы будут удалены.")
            .setPositiveButton("Удалить", (d, w) -> {
                String activeId = DnsStore.activeId(this);
                if (AquaVpnService.isRunning() && isPersonalServerInTab(tab, activeId)) stopDns();
                folder.tabs.remove(tab);
                expandedTabs.remove(tab.id);
                PersonalStore.save(this, folders);
                refresh();
            })
            .setNegativeButton("Отмена", null)
            .show();
    }

    private boolean isPersonalServerInTab(PersonalTab tab, String serverId) {
        if (serverId == null) return false;
        for (PersonalServer s : tab.servers) {
            if (s.id.equals(serverId)) return true;
        }
        return false;
    }

    private void showAddServerDialog(final PersonalFolder folder, final PersonalTab tab) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), dp(4));
        final EditText nameInput = makeInput("Название (например, Мой DNS)");
        final EditText primaryInput = makeInput("Основной DNS (1.1.1.1 или dns.example.com)");
        final EditText secondaryInput = makeInput("Дополнительный DNS (необязательно)");
        final EditText infoInput = makeInput("Что делает сервер (необязательно)");
        box.addView(nameInput);
        box.addView(primaryInput);
        box.addView(secondaryInput);
        box.addView(infoInput);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Новый DNS-сервер")
            .setView(box)
            .setPositiveButton("Сохранить", null)
            .setNegativeButton("Отмена", null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = nameInput.getText().toString().trim();
            String primary = primaryInput.getText().toString().trim();
            String secondary = secondaryInput.getText().toString().trim();
            String info = infoInput.getText().toString().trim();
            nameInput.setError(null);
            primaryInput.setError(null);
            secondaryInput.setError(null);
            if (name.isEmpty()) {
                nameInput.setError("Введите название");
                return;
            }
            if (!DnsStore.isValidHost(primary)) {
                primaryInput.setError("Некорректный IP или домен");
                return;
            }
            if (!secondary.isEmpty() && !DnsStore.isValidHost(secondary)) {
                secondaryInput.setError("Некорректный IP или домен");
                return;
            }
            if (secondary.equals(primary)) secondary = "";
            PersonalServer server = new PersonalServer(
                PersonalStore.newId("s"), name, primary,
                secondary.isEmpty() ? null : secondary,
                info.isEmpty() ? "Ваш DNS-сервер " + name + " (" + primary + ")." : info);
            tab.servers.add(server);
            PersonalStore.save(this, folders);
            expandedFolders.add(folder.id);
            expandedTabs.add(tab.id);
            dialog.dismiss();
            refresh();
            Toast.makeText(this, "DNS «" + name + "» добавлен", Toast.LENGTH_SHORT).show();
        }));
        dialog.show();
    }

    private void confirmDeleteServer(final PersonalTab tab, final PersonalServer server) {
        new AlertDialog.Builder(this)
            .setTitle("Удалить DNS?")
            .setMessage("Сервер «" + server.name + "» будет удалён.")
            .setPositiveButton("Удалить", (d, w) -> {
                if (AquaVpnService.isRunning() && server.id.equals(DnsStore.activeId(this))) stopDns();
                tab.servers.remove(server);
                PersonalStore.save(this, folders);
                refresh();
            })
            .setNegativeButton("Отмена", null)
            .show();
    }
}
