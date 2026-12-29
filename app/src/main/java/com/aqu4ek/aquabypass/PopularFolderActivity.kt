package com.aqu4ek.aquabypass

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class PopularFolderActivity : Activity() {

    private var folderId: String = "games"
    private var folderName: String = "Популярные DNS"

    private var scroll: ScrollView? = null
    private var content: LinearLayout? = null
    private var searchInput: EditText? = null
    private var tabsContainer: LinearLayout? = null
    private var footerText: TextView? = null
    private var loadButton: TextView? = null

    private val allTabs = ArrayList<CatalogTab>()
    private val expandedTabs = HashSet<String>()
    private var loading = false
    private var receiverRegistered = false
    private var themeSignature: String? = null

    private var pending: MainActivity.PendingActivation? = null

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val err = intent?.getStringExtra(AquaVpnService.EXTRA_ERROR)
            if (err != null) {
                Toast.makeText(this@PopularFolderActivity, "Ошибка VPN: $err", Toast.LENGTH_LONG).show()
            }
            renderTabs()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        folderId = intent.getStringExtra(EXTRA_FOLDER_ID) ?: "games"
        folderName = intent.getStringExtra(EXTRA_FOLDER_NAME) ?: "Популярные DNS"
        Theme.apply(this)
        themeSignature = Theme.signature()
        setContentView(buildRoot())
        showCached()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(AquaVpnService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
        receiverRegistered = true
        renderTabs()
        Catalog.autoRefreshIfNeeded(this) {
            allTabs.clear()
            allTabs.addAll(Catalog.tabsFor(this@PopularFolderActivity, folderId))
            renderTabs()
        }
    }

    override fun onResume() {
        super.onResume()
        if (Theme.signature() != themeSignature) {
            themeSignature = Theme.signature()
            Theme.apply(this)
            recreate()
        }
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

    private fun buildRoot(): View {
        val sc = ScrollView(this)
        scroll = sc
        sc.setBackgroundColor(MainActivity.BG)
        sc.isFillViewport = true

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18), dp(16), dp(18), dp(28))
        sc.addView(root)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL

        val back = tv("‹", 30f, MainActivity.ACCENT, true)
        back.gravity = Gravity.CENTER
        back.setPadding(dp(4), 0, dp(14), dp(6))
        back.isClickable = true
        back.setOnClickListener { finish() }
        header.addView(back)

        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        titles.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        titles.addView(tv(folderName, 21f, MainActivity.TEXT, true))
        titles.addView(
            tv(
                "Нажми чтобы включить DNS. Зажми чтобы узнать о нем.",
                11f, MainActivity.MUTED, false
            )
        )
        header.addView(titles)
        root.addView(header)

        val search = EditText(this)
        searchInput = search
        search.hint = "Поиск вкладок..."
        search.inputType = InputType.TYPE_CLASS_TEXT
        search.setTextColor(MainActivity.TEXT)
        search.setHintTextColor(MainActivity.MUTED)
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        search.isSingleLine = true
        search.background = rounded(MainActivity.INPUT_BG, 13, MainActivity.INPUT_BORDER, 1)
        search.setPadding(dp(14), dp(11), dp(14), dp(11))
        search.layoutParams = lpMatchWrap(dp(14), 0)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderTabs()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        root.addView(search)

        val footer = tv("", 12f, MainActivity.FOOTER_TEXT, false)
        footerText = footer
        footer.setPadding(0, dp(10), 0, dp(4))
        root.addView(footer)

        val load = tv("Загрузить список", 14f, MainActivity.ACCENT, true)
        loadButton = load
        load.gravity = Gravity.CENTER
        load.setPadding(dp(14), dp(13), dp(14), dp(13))
        load.background = RippleDrawable(
            ColorStateList.valueOf(0x33B266FF),
            rounded(0xFF1A1230.toInt(), 14, MainActivity.ACCENT_DARK, 1),
            null
        )
        load.isClickable = true
        load.isFocusable = true
        load.layoutParams = lpMatchWrap(dp(10), 0)
        load.setOnClickListener {
            if (Catalog.isManualRunning()) return@setOnClickListener
            startDownload()
        }
        root.addView(load)

        val tabs = LinearLayout(this)
        tabsContainer = tabs
        tabs.orientation = LinearLayout.VERTICAL
        tabs.layoutParams = lpMatchWrap(dp(6), 0)
        root.addView(tabs)

        return sc
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(searchInput?.windowToken, 0)
        } catch (_: Exception) {
        }
    }

    private fun showCached() {
        if (Catalog.hasCache(this)) {
            allTabs.clear()
            allTabs.addAll(Catalog.tabsFor(this, folderId))
        }
        renderTabs()
    }

    private fun refreshFooter() {
        val cached = Catalog.hasCache(this)
        footerText?.text = if (cached)
            "Проверенные  ·  обновлено " + Catalog.formatTime(Catalog.cachedTime(this)) +
                "\n" + Catalog.UPDATE_NOTE
        else
            "Надо загрузить.  ·  Проверенные\n" + Catalog.UPDATE_NOTE
        footerText?.setLineSpacing(dp(2).toFloat(), 1f)
        loadButton?.visibility = View.VISIBLE
        if (!loading) {
            loadButton?.text = if (cached) "Обновить DNS-сервера сейчас" else "Загрузить список"
        }
        searchInput?.visibility = if (cached) View.VISIBLE else View.GONE
    }

    private fun startDownload() {
        if (loading || Catalog.isManualRunning()) return
        loading = true
        hideKeyboard()
        val before = Catalog.cachedTime(this)
        loadButton?.text = "Обновление..."
        Catalog.refreshNow(this) {
            loading = false
            allTabs.clear()
            allTabs.addAll(Catalog.tabsFor(this@PopularFolderActivity, folderId))
            renderTabs()
            if (Catalog.cachedTime(this@PopularFolderActivity) > before) {
                Toast.makeText(this@PopularFolderActivity, "Список обновлён", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@PopularFolderActivity, "Не удалось обновить список", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun renderTabs() {
        val container = tabsContainer ?: return
        refreshFooter()
        container.removeAllViews()

        if (!Catalog.hasCache(this)) {
            val placeholder = tv(
                "Сервера не хранятся в приложении. Нажми «Загрузить список», " +
                    "чтобы получить проверенные DNS из интернета.",
                13f, MainActivity.MUTED, false
            )
            placeholder.setLineSpacing(dp(2).toFloat(), 1f)
            placeholder.setPadding(dp(4), dp(14), dp(4), dp(14))
            container.addView(placeholder)
            return
        }

        val query = searchInput?.text?.toString() ?: ""
        val filtered = Catalog.filter(allTabs, query)
        if (filtered.isEmpty()) {
            val empty = tv("Ничего не найдено.", 13f, MainActivity.MUTED, false)
            empty.setPadding(dp(4), dp(14), dp(4), dp(14))
            container.addView(empty)
            return
        }
        for (tab in filtered) {
            container.addView(buildTabCard(tab))
        }
    }

    private fun buildTabCard(tab: CatalogTab): View {
        val expanded = expandedTabs.contains(tab.id)
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(14), dp(13), dp(14), dp(13))
        card.layoutParams = lpMatchWrap(0, dp(9))
        card.background = rounded(
            MainActivity.CARD, 15,
            if (expanded) MainActivity.ACCENT else MainActivity.BORDER, if (expanded) 2 else 1
        )

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.isClickable = true

        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        left.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        left.addView(tv(tab.name, 15f, MainActivity.TEXT, true))
        if (tab.description.isNotEmpty()) {
            val desc = tv(tab.description, 12f, MainActivity.MUTED, false)
            desc.setPadding(0, dp(3), 0, 0)
            left.addView(desc)
        }
        header.addView(left)

        val arrow = tv(if (expanded) "▾" else "▸", 18f, MainActivity.ACCENT, true)
        arrow.setPadding(dp(10), 0, 0, 0)
        header.addView(arrow)
        header.setOnClickListener {
            if (expanded) expandedTabs.remove(tab.id)
            else expandedTabs.add(tab.id)
            renderTabs()
        }
        card.addView(header)

        if (expanded) {
            for (server in tab.servers) {
                val fullId = MainActivity.catalogServerId(folderId, tab.id, server.id)
                var info = server.info.trim()
                if (info.isEmpty()) info = "Публичный DNS-сервер ${server.name}."
                card.addView(
                    buildServerRow(
                        fullId, server.name, server.primary,
                        server.secondary, info
                    )
                )
            }
        }
        return card
    }

    private fun buildServerRow(
        id: String,
        name: String,
        primary: String,
        secondary: String?,
        info: String
    ): View {
        val active = AquaVpnService.isRunning() && id == DnsStore.activeId(this)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12), dp(10), dp(6), dp(10))
        row.layoutParams = lpMatchWrap(dp(9), 0)
        row.background = RippleDrawable(
            ColorStateList.valueOf(if (active) 0x55B266FF else 0x22B266FF),
            rounded(
                if (active) MainActivity.CARD_ACTIVE else MainActivity.SERVER_BG, 12,
                if (active) MainActivity.ACCENT else MainActivity.BORDER, if (active) 2 else 1
            ),
            null
        )
        row.isClickable = true
        row.isFocusable = true
        row.setOnClickListener { onServerTap(id, name, primary, secondary) }
        row.setOnLongClickListener {
            showServerInfoDialog(id, name, primary, secondary, info)
            true
        }

        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        left.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )

        val nameRow = LinearLayout(this)
        nameRow.orientation = LinearLayout.HORIZONTAL
        nameRow.gravity = Gravity.CENTER_VERTICAL
        nameRow.addView(tv(name, 14f, if (active) MainActivity.ACCENT else MainActivity.TEXT, true))
        if (active) {
            val badge = tv("АКТИВЕН", 9f, 0xFF120D1C.toInt(), true)
            badge.background = rounded(MainActivity.ACCENT, 6, 0, 0)
            badge.setPadding(dp(6), dp(2), dp(6), dp(2))
            val blp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            blp.marginStart = dp(7)
            nameRow.addView(badge, blp)
        }
        left.addView(nameRow)

        val addr = primary + if (secondary != null && secondary.isNotEmpty()) "  ·  $secondary" else ""
        val addrView = tv(addr, 12f, if (active) MainActivity.ACCENT else MainActivity.MUTED, false)
        addrView.setPadding(0, dp(2), 0, 0)
        left.addView(addrView)
        row.addView(left)

        val indicator = tv(
            if (active) "✓" else "›", 19f,
            if (active) MainActivity.ACCENT else MainActivity.MUTED, false
        )
        indicator.gravity = Gravity.CENTER
        indicator.setPadding(dp(10), 0, dp(8), 0)
        row.addView(indicator)
        return row
    }

    private fun onServerTap(id: String, name: String, primary: String, secondary: String?) {
        val activeId = DnsStore.activeId(this)
        if (AquaVpnService.isRunning() && id == activeId) {
            stopDns()
            return
        }
        val p = MainActivity.PendingActivation(id, name, primary, secondary)
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            pending = p
            startActivityForResult(prepare, REQ_VPN)
        } else {
            startDns(p)
        }
    }

    private fun startDns(p: MainActivity.PendingActivation) {
        val intent = Intent(this, AquaVpnService::class.java)
        intent.action = AquaVpnService.ACTION_START
        intent.putExtra(AquaVpnService.EXTRA_ID, p.id)
        intent.putExtra(AquaVpnService.EXTRA_NAME, p.name)
        intent.putExtra(AquaVpnService.EXTRA_PRIMARY, p.primary)
        intent.putExtra(AquaVpnService.EXTRA_SECONDARY, p.secondary ?: "")
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent)
            else startService(intent)
            Toast.makeText(this, "Включаю DNS: ${p.name}", Toast.LENGTH_SHORT).show()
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
            val p = pending
            pending = null
            if (resultCode == RESULT_OK && p != null) startDns(p)
            else Toast.makeText(this, "Разрешение на VPN не выдано", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showServerInfoDialog(
        id: String,
        name: String,
        primary: String,
        secondary: String?,
        info: String
    ) {
        val active = AquaVpnService.isRunning() && id == DnsStore.activeId(this)
        val msg = StringBuilder()
        msg.append(info)
        msg.append("\n\nАдреса: ").append(primary)
        if (secondary != null && secondary.isNotEmpty()) msg.append(" · ").append(secondary)
        msg.append("\n\nНажми «Включить», чтобы использовать этот DNS.")
        AlertDialog.Builder(this)
            .setTitle(name)
            .setMessage(msg.toString())
            .setPositiveButton(if (active) "Отключить" else "Включить") { _, _ ->
                onServerTap(id, name, primary, secondary)
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    companion object {
        const val EXTRA_FOLDER_ID = "folder_id"
        const val EXTRA_FOLDER_NAME = "folder_name"

        private const val REQ_VPN = 201
    }
}
