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

import java.util.List;
import java.util.UUID;

public class MainActivity extends Activity {

    private static final int REQ_VPN = 101;
    private static final int REQ_NOTIFICATIONS = 102;

    private static final int BG = 0xFF0B1620;
    private static final int CARD = 0xFF11222E;
    private static final int CARD_ACTIVE = 0xFF0F3636;
    private static final int BORDER = 0xFF1E3645;
    private static final int ACCENT = 0xFF2EE6D6;
    private static final int ACCENT_DARK = 0xFF0E7C74;
    private static final int TEXT = 0xFFF2F7FA;
    private static final int MUTED = 0xFF8AA0AE;
    private static final int DANGER = 0xFFFF6B6B;
    private static final int INPUT_BG = 0xFF0B1620;
    private static final int INPUT_BORDER = 0xFF24404F;

    private LinearLayout statusCard;
    private TextView statusTitle;
    private TextView statusDetails;
    private TextView statusHint;
    private LinearLayout listContainer;
    private TextView countText;

    private DnsEntry pendingEntry;
    private boolean receiverRegistered = false;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refresh();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildRoot());
        maybeRequestNotificationPermission();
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

    private TextView textView(String text, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        if (bold) tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return tv;
    }

    private View buildRoot() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(28));
        scroll.addView(root);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo);
        header.addView(logo, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titlesLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titlesLp.setMarginStart(dp(12));
        titles.setLayoutParams(titlesLp);

        titles.addView(textView("AquaBypass", 24f, TEXT, true));
        TextView subtitle = textView("Переключатель DNS в один клик", 13f, MUTED, false);
        subtitle.setPadding(0, dp(2), 0, 0);
        titles.addView(subtitle);
        header.addView(titles);
        root.addView(header);

        // Status card
        statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.VERTICAL);
        statusCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(20);
        statusCard.setLayoutParams(cardLp);

        TextView statusLabel = textView("СТАТУС", 11f, ACCENT, true);
        statusLabel.setLetterSpacing(0.12f);
        statusCard.addView(statusLabel);

        statusTitle = textView("", 21f, TEXT, true);
        statusTitle.setPadding(0, dp(6), 0, 0);
        statusCard.addView(statusTitle);

        statusDetails = textView("", 13f, MUTED, false);
        statusDetails.setPadding(0, dp(4), 0, 0);
        statusCard.addView(statusDetails);

        statusHint = textView("", 12f, MUTED, false);
        statusHint.setPadding(0, dp(10), 0, 0);
        statusHint.setLineSpacing(dp(2), 1f);
        statusCard.addView(statusHint);
        root.addView(statusCard);

        // Section header
        LinearLayout sectionRow = new LinearLayout(this);
        sectionRow.setOrientation(LinearLayout.HORIZONTAL);
        sectionRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sectionLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sectionLp.topMargin = dp(24);
        sectionLp.bottomMargin = dp(10);
        sectionRow.setLayoutParams(sectionLp);

        TextView sectionTitle = textView("DNS-СЕРВЕРЫ", 12f, MUTED, true);
        sectionTitle.setLetterSpacing(0.1f);
        sectionRow.addView(sectionTitle, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        countText = textView("", 12f, ACCENT, true);
        sectionRow.addView(countText);
        root.addView(sectionRow);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(listContainer);

        // Add button
        TextView addButton = textView("＋  Добавить DNS-сервер", 16f, ACCENT, true);
        addButton.setGravity(Gravity.CENTER);
        addButton.setPadding(dp(16), dp(16), dp(16), dp(16));
        addButton.setBackground(new RippleDrawable(
            ColorStateList.valueOf(0x332EE6D6),
            rounded(0xFF102A35, 16, ACCENT_DARK, 1),
            null));
        addButton.setClickable(true);
        addButton.setFocusable(true);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.topMargin = dp(6);
        addButton.setLayoutParams(addLp);
        addButton.setOnClickListener(v -> showAddDialog());
        root.addView(addButton);

        // Footer
        TextView footer = textView(
            "При включении Android попросит разрешить VPN-подключение. " +
                "AquaBypass использует локальный VPN только для перехвата DNS-запросов " +
                "(10.111.222.2 и 10.111.222.3) — остальной трафик идёт напрямую, " +
                "как обычно. Root не требуется.",
            12f, MUTED, false);
        footer.setLineSpacing(dp(2), 1f);
        footer.setPadding(0, dp(22), 0, 0);
        root.addView(footer);

        return scroll;
    }

    private void refresh() {
        String activeId = DnsStore.activeId(this);
        if (!AquaVpnService.isRunning() && activeId != null) {
            DnsStore.setActiveId(this, null);
        }
        List<DnsEntry> entries = DnsStore.all(this);
        DnsEntry active = null;
        if (AquaVpnService.isRunning()) {
            for (DnsEntry e : entries) {
                if (e.id.equals(activeId)) {
                    active = e;
                    break;
                }
            }
        }

        if (active != null) {
            statusCard.setBackground(rounded(CARD_ACTIVE, 18, ACCENT, 2));
            statusTitle.setText("Активен: " + active.name);
            statusDetails.setText("DNS: " + active.primary +
                (active.secondary != null ? "  ·  " + active.secondary : ""));
            statusHint.setText("Нажмите на активный сервер в списке, чтобы вернуть DNS сети.");
        } else {
            statusCard.setBackground(rounded(CARD, 18, BORDER, 1));
            statusTitle.setText("DNS не изменён");
            statusDetails.setText("Используется DNS-сервер вашей сети");
            statusHint.setText("Нажмите на любой сервер ниже — переключение в один клик.");
        }

        countText.setText(String.valueOf(entries.size()));
        listContainer.removeAllViews();
        for (DnsEntry entry : entries) {
            listContainer.addView(createCard(entry, active != null && entry.id.equals(active.id)));
        }
    }

    private View createCard(final DnsEntry entry, boolean isActive) {
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(14), dp(8), dp(14));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(10);
        card.setLayoutParams(cardLp);
        card.setBackground(new RippleDrawable(
            ColorStateList.valueOf(isActive ? 0x552EE6D6 : 0x222EE6D6),
            rounded(isActive ? CARD_ACTIVE : CARD, 16, isActive ? ACCENT : BORDER, isActive ? 2 : 1),
            null));
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> onEntryClick(entry));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        nameRow.addView(textView(entry.name, 17f, TEXT, true));
        if (isActive) {
            TextView badge = textView("АКТИВЕН", 10f, 0xFF052325, true);
            badge.setBackground(rounded(ACCENT, 6, 0, 0));
            badge.setPadding(dp(7), dp(2), dp(7), dp(2));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            badgeLp.setMarginStart(dp(8));
            nameRow.addView(badge, badgeLp);
        }
        left.addView(nameRow);

        String addresses = entry.primary + (entry.secondary != null ? "  ·  " + entry.secondary : "");
        TextView addressView = textView(addresses, 13f, isActive ? ACCENT : MUTED, false);
        addressView.setPadding(0, dp(4), 0, 0);
        left.addView(addressView);
        card.addView(left);

        if (entry.custom) {
            TextView delete = textView("✕", 18f, DANGER, true);
            delete.setGravity(Gravity.CENTER);
            delete.setPadding(dp(12), dp(8), dp(12), dp(8));
            delete.setClickable(true);
            delete.setFocusable(true);
            delete.setOnClickListener(v -> confirmDelete(entry));
            card.addView(delete);
        } else {
            TextView arrow = textView(isActive ? "✓" : "›", 22f, isActive ? ACCENT : MUTED, false);
            arrow.setGravity(Gravity.CENTER);
            arrow.setPadding(dp(12), 0, dp(12), 0);
            card.addView(arrow);
        }

        return card;
    }

    private void onEntryClick(DnsEntry entry) {
        String activeId = DnsStore.activeId(this);
        if (AquaVpnService.isRunning() && entry.id.equals(activeId)) {
            stopDns();
            return;
        }
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) {
            pendingEntry = entry;
            startActivityForResult(prepare, REQ_VPN);
        } else {
            startDns(entry);
        }
    }

    private void startDns(DnsEntry entry) {
        Intent intent = new Intent(this, AquaVpnService.class);
        intent.setAction(AquaVpnService.ACTION_START);
        intent.putExtra(AquaVpnService.EXTRA_ID, entry.id);
        intent.putExtra(AquaVpnService.EXTRA_NAME, entry.name);
        intent.putExtra(AquaVpnService.EXTRA_PRIMARY, entry.primary);
        intent.putExtra(AquaVpnService.EXTRA_SECONDARY, entry.secondary == null ? "" : entry.secondary);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
            Toast.makeText(this, "Включаю DNS: " + entry.name, Toast.LENGTH_SHORT).show();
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
            DnsEntry entry = pendingEntry;
            pendingEntry = null;
            if (resultCode == RESULT_OK && entry != null) {
                startDns(entry);
            } else {
                Toast.makeText(this, "Разрешение на VPN не выдано", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showAddDialog() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(24), dp(12), dp(24), dp(8));

        final EditText nameInput = makeInput("Название (например, Мой DNS)", InputType.TYPE_CLASS_TEXT);
        final EditText primaryInput = makeInput(
            "Основной DNS (например, 1.1.1.1)",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText secondaryInput = makeInput(
            "Дополнительный DNS (необязательно)",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        container.addView(nameInput);
        container.addView(primaryInput);
        container.addView(secondaryInput);

        TextView hint = textView("Поддерживаются IPv4 и IPv6 адреса.", 12f, MUTED, false);
        hint.setPadding(dp(4), dp(10), 0, 0);
        container.addView(hint);

        final AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Новый DNS-сервер")
            .setView(container)
            .setPositiveButton("Сохранить", null)
            .setNegativeButton("Отмена", null)
            .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = nameInput.getText().toString().trim();
            String primary = primaryInput.getText().toString().trim();
            String secondaryRaw = secondaryInput.getText().toString().trim();
            String secondary = secondaryRaw.isEmpty() ? null : secondaryRaw;

            nameInput.setError(null);
            primaryInput.setError(null);
            secondaryInput.setError(null);

            if (name.isEmpty()) {
                nameInput.setError("Введите название");
                return;
            }
            if (!DnsStore.isValidIp(primary)) {
                primaryInput.setError("Некорректный IP-адрес");
                return;
            }
            if (secondary != null && !DnsStore.isValidIp(secondary)) {
                secondaryInput.setError("Некорректный IP-адрес");
                return;
            }

            DnsEntry entry = new DnsEntry(
                "custom_" + UUID.randomUUID(),
                name,
                primary,
                primary.equals(secondary) ? null : secondary,
                true
            );
            DnsStore.addCustom(this, entry);
            dialog.dismiss();
            refresh();
            Toast.makeText(this, "DNS «" + name + "» добавлен", Toast.LENGTH_SHORT).show();
        }));
        dialog.show();
    }

    private EditText makeInput(String hint, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setTextColor(TEXT);
        et.setHintTextColor(MUTED);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        et.setSingleLine(true);
        et.setBackground(rounded(INPUT_BG, 12, INPUT_BORDER, 1));
        et.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        et.setLayoutParams(lp);
        return et;
    }

    private void confirmDelete(final DnsEntry entry) {
        new AlertDialog.Builder(this)
            .setTitle("Удалить DNS?")
            .setMessage("Сервер «" + entry.name + "» будет удалён из списка.")
            .setPositiveButton("Удалить", (dialog, which) -> {
                if (AquaVpnService.isRunning() && entry.id.equals(DnsStore.activeId(this))) {
                    stopDns();
                }
                DnsStore.removeCustom(this, entry.id);
                refresh();
            })
            .setNegativeButton("Отмена", null)
            .show();
    }
}
