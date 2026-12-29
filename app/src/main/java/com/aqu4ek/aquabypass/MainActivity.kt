package com.aqu4ek.aquabypass

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.UUID

class MainActivity : Activity() {

    companion object {
        private const val REQ_VPN = 101
        private const val REQ_NOTIFICATIONS = 102

        private const val BG = 0xFF0B1620.toInt()
        private const val CARD = 0xFF11222E.toInt()
        private const val CARD_ACTIVE = 0xFF0F3636.toInt()
        private const val BORDER = 0xFF1E3645.toInt()
        private const val ACCENT = 0xFF2EE6D6.toInt()
        private const val ACCENT_DARK = 0xFF0E7C74.toInt()
        private const val TEXT = 0xFFF2F7FA.toInt()
        private const val MUTED = 0xFF8AA0AE.toInt()
        private const val DANGER = 0xFFFF6B6B.toInt()
        private const val INPUT_BG = 0xFF0B1620.toInt()
        private const val INPUT_BORDER = 0xFF24404F.toInt()
    }

    private lateinit var statusCard: LinearLayout
    private lateinit var statusLabel: TextView
    private lateinit var statusTitle: TextView
    private lateinit var statusDetails: TextView
    private lateinit var statusHint: TextView
    private lateinit var listContainer: LinearLayout
    private lateinit var countText: TextView

    private var pendingEntry: DnsEntry? = null
    private var receiverRegistered = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildRoot())
        maybeRequestNotificationPermission()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(AquaVpnService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(stateReceiver, filter)
        }
        receiverRegistered = true
        refresh()
    }

    override fun onStop() {
        super.onStop()
        if (receiverRegistered) {
            try {
                unregisterReceiver(stateReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
        }
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(
        fill: Int,
        radiusDp: Int,
        strokeColor: Int = 0,
        strokeWidthDp: Int = 0
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(fill)
        if (strokeWidthDp > 0) setStroke(dp(strokeWidthDp), strokeColor)
    }

    private fun buildRoot(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(BG)
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(28))
        }
        scroll.addView(root)

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_logo)
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        }
        header.addView(logo)
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            }
        }
        titles.addView(TextView(this).apply {
            text = "AquaBypass"
            setTextColor(TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTypeface(typeface, Typeface.BOLD)
        })
        titles.addView(TextView(this).apply {
            text = "Переключатель DNS в один клик"
            setTextColor(MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(2), 0, 0)
        })
        header.addView(titles)
        root.addView(header)

        // Status card
        statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
        }
        statusLabel = TextView(this).apply {
            text = "СТАТУС"
            setTextColor(ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.12f
        }
        statusTitle = TextView(this).apply {
            setTextColor(TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(6), 0, 0)
        }
        statusDetails = TextView(this).apply {
            setTextColor(MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(4), 0, 0)
        }
        statusHint = TextView(this).apply {
            setTextColor(MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(10), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        statusCard.addView(statusLabel)
        statusCard.addView(statusTitle)
        statusCard.addView(statusDetails)
        statusCard.addView(statusHint)
        root.addView(statusCard)

        // Section header
        val sectionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(24); bottomMargin = dp(10) }
        }
        sectionRow.addView(TextView(this).apply {
            text = "DNS-СЕРВЕРЫ"
            setTextColor(MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.1f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        countText = TextView(this).apply {
            setTextColor(ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
        }
        sectionRow.addView(countText)
        root.addView(sectionRow)

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(listContainer)

        // Add button
        val addButton = TextView(this).apply {
            text = "＋  Добавить DNS-сервер"
            setTextColor(ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = RippleDrawable(
                ColorStateList.valueOf(0x332EE6D6),
                rounded(0xFF102A35.toInt(), 16, ACCENT_DARK, 1),
                null
            )
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            setOnClickListener { showAddDialog() }
        }
        root.addView(addButton)

        // Footer
        root.addView(TextView(this).apply {
            text = "При включении Android попросит разрешить VPN-подключение. " +
                "AquaBypass использует локальный VPN только для перехвата DNS-запросов " +
                "(10.111.222.2 и 10.111.222.3) — остальной трафик идёт напрямую, " +
                "как обычно. Root не требуется."
            setTextColor(MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(0, dp(22), 0, 0)
        })

        return scroll
    }

    private fun refresh() {
        val activeId = DnsStore.activeId(this)
        if (!AquaVpnService.isRunning && activeId != null) {
            // Stale state left after the service was killed by the system.
            DnsStore.setActiveId(this, null)
        }
        val entries = DnsStore.all(this)
        val active = if (AquaVpnService.isRunning) {
            entries.firstOrNull { it.id == activeId }
        } else null

        if (active != null) {
            statusCard.background = rounded(CARD_ACTIVE, 18, ACCENT, 2)
            statusTitle.text = "Активен: ${active.name}"
            statusDetails.text = "DNS: ${active.primary}" + (active.secondary?.let { "  ·  $it" } ?: "")
            statusHint.text = "Нажмите на активный сервер в списке, чтобы вернуть DNS сети."
        } else {
            statusCard.background = rounded(CARD, 18, BORDER, 1)
            statusTitle.text = "DNS не изменён"
            statusDetails.text = "Используется DNS-сервер вашей сети"
            statusHint.text = "Нажмите на любой сервер ниже — переключение в один клик."
        }

        countText.text = entries.size.toString()
        listContainer.removeAllViews()
        for (entry in entries) {
            listContainer.addView(createCard(entry, active != null && entry.id == active.id))
        }
    }

    private fun createCard(entry: DnsEntry, isActive: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(8), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        val shape = rounded(
            if (isActive) CARD_ACTIVE else CARD,
            16,
            if (isActive) ACCENT else BORDER,
            if (isActive) 2 else 1
        )
        card.background = RippleDrawable(
            ColorStateList.valueOf(if (isActive) 0x552EE6D6 else 0x222EE6D6),
            shape,
            null
        )
        card.isClickable = true
        card.isFocusable = true
        card.setOnClickListener { onEntryClick(entry) }

        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val nameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        nameRow.addView(TextView(this).apply {
            text = entry.name
            setTextColor(TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTypeface(typeface, Typeface.BOLD)
        })
        if (isActive) {
            nameRow.addView(TextView(this).apply {
                text = "АКТИВЕН"
                setTextColor(0xFF052325.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setTypeface(typeface, Typeface.BOLD)
                background = rounded(ACCENT, 6)
                setPadding(dp(7), dp(2), dp(7), dp(2))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(8) }
            })
        }
        left.addView(nameRow)

        val addresses = entry.primary + (entry.secondary?.let { "  ·  $it" } ?: "")
        left.addView(TextView(this).apply {
            text = addresses
            setTextColor(if (isActive) ACCENT else MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(4), 0, 0)
        })
        card.addView(left)

        if (entry.custom) {
            val delete = TextView(this).apply {
                text = "✕"
                setTextColor(DANGER)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                isClickable = true
                isFocusable = true
                setOnClickListener { confirmDelete(entry) }
            }
            card.addView(delete)
        } else {
            card.addView(TextView(this).apply {
                text = if (isActive) "✓" else "›"
                setTextColor(if (isActive) ACCENT else MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(12), 0)
            })
        }

        return card
    }

    private fun onEntryClick(entry: DnsEntry) {
        val activeId = DnsStore.activeId(this)
        if (AquaVpnService.isRunning && entry.id == activeId) {
            stopDns()
            return
        }
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            pendingEntry = entry
            @Suppress("DEPRECATION")
            startActivityForResult(prepare, REQ_VPN)
        } else {
            startDns(entry)
        }
    }

    private fun startDns(entry: DnsEntry) {
        val intent = Intent(this, AquaVpnService::class.java).apply {
            action = AquaVpnService.ACTION_START
            putExtra(AquaVpnService.EXTRA_ID, entry.id)
            putExtra(AquaVpnService.EXTRA_NAME, entry.name)
            putExtra(AquaVpnService.EXTRA_PRIMARY, entry.primary)
            putExtra(AquaVpnService.EXTRA_SECONDARY, entry.secondary ?: "")
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            Toast.makeText(this, "Включаю DNS: ${entry.name}", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось запустить VPN: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopDns() {
        try {
            startService(Intent(this, AquaVpnService::class.java).setAction(AquaVpnService.ACTION_STOP))
            Toast.makeText(this, "DNS возвращён к настройкам сети", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN) {
            val entry = pendingEntry
            pendingEntry = null
            if (resultCode == RESULT_OK && entry != null) {
                startDns(entry)
            } else {
                Toast.makeText(this, "Разрешение на VPN не выдано", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showAddDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(8))
        }
        val nameInput = makeInput("Название (например, Мой DNS)", InputType.TYPE_CLASS_TEXT)
        val primaryInput = makeInput(
            "Основной DNS (например, 1.1.1.1)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        )
        val secondaryInput = makeInput(
            "Дополнительный DNS (необязательно)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        )
        container.addView(nameInput)
        container.addView(primaryInput)
        container.addView(secondaryInput)
        container.addView(TextView(this).apply {
            text = "Поддерживаются IPv4 и IPv6 адреса."
            setTextColor(MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(4), dp(10), 0, 0)
        })

        val dialog = AlertDialog.Builder(this)
            .setTitle("Новый DNS-сервер")
            .setView(container)
            .setPositiveButton("Сохранить", null)
            .setNegativeButton("Отмена", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim()
                val primary = primaryInput.text.toString().trim()
                val secondary = secondaryInput.text.toString().trim().ifBlank { null }

                nameInput.error = null
                primaryInput.error = null
                secondaryInput.error = null

                if (name.isEmpty()) {
                    nameInput.error = "Введите название"
                    return@setOnClickListener
                }
                if (!DnsStore.isValidIp(primary)) {
                    primaryInput.error = "Некорректный IP-адрес"
                    return@setOnClickListener
                }
                if (secondary != null && !DnsStore.isValidIp(secondary)) {
                    secondaryInput.error = "Некорректный IP-адрес"
                    return@setOnClickListener
                }

                val entry = DnsEntry(
                    id = "custom_" + UUID.randomUUID().toString(),
                    name = name,
                    primary = primary,
                    secondary = if (secondary == primary) null else secondary,
                    custom = true
                )
                DnsStore.addCustom(this, entry)
                dialog.dismiss()
                refresh()
                Toast.makeText(this, "DNS «$name» добавлен", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun makeInput(hint: String, inputType: Int): EditText {
        return EditText(this).apply {
            this.hint = hint
            this.inputType = inputType
            setTextColor(TEXT)
            setHintTextColor(MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setSingleLine(true)
            background = rounded(INPUT_BG, 12, INPUT_BORDER, 1)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
    }

    private fun confirmDelete(entry: DnsEntry) {
        AlertDialog.Builder(this)
            .setTitle("Удалить DNS?")
            .setMessage("Сервер «${entry.name}» будет удалён из списка.")
            .setPositiveButton("Удалить") { _, _ ->
                if (AquaVpnService.isRunning && DnsStore.activeId(this) == entry.id) {
                    stopDns()
                }
                DnsStore.removeCustom(this, entry.id)
                refresh()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }
}
