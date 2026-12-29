package com.aqu4ek.aquabypass

import android.Manifest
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
import android.text.TextUtils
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

class MainActivity : Activity() {

    class PendingActivation(
        val id: String,
        val name: String,
        val primary: String,
        val secondary: String?
    )

    private var themeSignature: String? = null

    private var scroll: ScrollView? = null
    private var statusCard: LinearLayout? = null
    private var statusTitle: TextView? = null
    private var statusDetails: TextView? = null
    private var statusHint: TextView? = null
    private var tabPersonal: TextView? = null
    private var tabPopular: TextView? = null
    private var content: LinearLayout? = null

    private var currentTab = TAB_PERSONAL
    private var folders: MutableList<PersonalFolder> = ArrayList()
    private val expandedFolders = HashSet<String>()
    private val expandedTabs = HashSet<String>()

    private var pending: PendingActivation? = null
    private var receiverRegistered = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val err = intent?.getStringExtra(AquaVpnService.EXTRA_ERROR)
            if (err != null) {
                Toast.makeText(this@MainActivity, "Ошибка VPN: $err", Toast.LENGTH_LONG).show()
            }
            refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.apply(this)
        themeSignature = Theme.signature()
        setContentView(buildRoot())
        maybeRequestNotificationPermission()
        CatalogScheduler.schedule(this)
        refresh()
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
        refresh()
        Catalog.autoRefreshIfNeeded(this) { refresh() }
    }

    override fun onResume() {
        super.onResume()
        if (Theme.signature() != themeSignature) {
            themeSignature = Theme.signature()
            Theme.apply(this)
            recreate()
            return
        }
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
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }
    }

    // ---------- UI helpers ----------

    fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    fun rounded(fill: Int, radiusDp: Int, strokeColor: Int, strokeWidthDp: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(radiusDp).toFloat()
        d.setColor(fill)
        if (strokeWidthDp > 0) d.setStroke(dp(strokeWidthDp), strokeColor)
        return d
    }

    fun tv(text: String, sizeSp: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(color)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        return t
    }

    fun lpMatchWrap(topMargin: Int, bottomMargin: Int): LinearLayout.LayoutParams {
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
        sc.setBackgroundColor(BG)
        sc.isFillViewport = true

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18), dp(18), dp(18), dp(28))
        sc.addView(root)

        // Header
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val logo = ImageView(this)
        logo.setImageResource(R.drawable.ic_logo)
        logo.setColorFilter(ACCENT)
        header.addView(logo, LinearLayout.LayoutParams(dp(42), dp(42)))
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        val titlesLp = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        titlesLp.marginStart = dp(12)
        titles.layoutParams = titlesLp
        titles.addView(tv("AquaBypass", 23f, TEXT, true))
        titles.addView(tv("Переключатель DNS в один клик", 12f, MUTED, false))
        header.addView(titles)

        val gear = tv("⚙", 22f, ACCENT, true)
        gear.gravity = Gravity.CENTER
        gear.setPadding(dp(10), dp(4), dp(2), dp(4))
        gear.isClickable = true
        gear.isFocusable = true
        gear.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        header.addView(gear)
        root.addView(header)

        // Status card
        val card = LinearLayout(this)
        statusCard = card
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16), dp(13), dp(16), dp(13))
        card.layoutParams = lpMatchWrap(dp(16), 0)
        val label = tv("СТАТУС", 10f, ACCENT, true)
        label.letterSpacing = 0.12f
        card.addView(label)
        val title = tv("", 17f, TEXT, true)
        statusTitle = title
        title.setPadding(0, dp(5), 0, 0)
        card.addView(title)
        val details = tv("", 12f, MUTED, false)
        statusDetails = details
        details.setPadding(0, dp(3), 0, 0)
        card.addView(details)
        val hintView = tv("", 11f, MUTED, false)
        statusHint = hintView
        hintView.setPadding(0, dp(7), 0, 0)
        card.addView(hintView)
        root.addView(card)

        // Main tabs
        val tabRow = LinearLayout(this)
        tabRow.orientation = LinearLayout.HORIZONTAL
        tabRow.layoutParams = lpMatchWrap(dp(14), 4)

        val personal = tv("Персональный DNS", 13f, TEXT, true)
        tabPersonal = personal
        personal.gravity = Gravity.CENTER
        personal.setPadding(dp(6), dp(11), dp(6), dp(11))
        personal.isClickable = true
        val pLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        pLp.marginEnd = dp(5)
        personal.layoutParams = pLp
        personal.setOnClickListener { switchTab(TAB_PERSONAL) }
        tabRow.addView(personal)

        val popular = tv("Популярные DNS", 13f, TEXT, true)
        tabPopular = popular
        popular.gravity = Gravity.CENTER
        popular.setPadding(dp(6), dp(11), dp(6), dp(11))
        popular.isClickable = true
        val popLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        popLp.marginStart = dp(5)
        popular.layoutParams = popLp
        popular.setOnClickListener { switchTab(TAB_POPULAR) }
        tabRow.addView(popular)
        root.addView(tabRow)

        val contentView = LinearLayout(this)
        content = contentView
        contentView.orientation = LinearLayout.VERTICAL
        contentView.layoutParams = lpMatchWrap(dp(10), 0)
        root.addView(contentView)

        return sc
    }

    private fun switchTab(tab: Int) {
        if (currentTab == tab) return
        currentTab = tab
        scroll?.scrollTo(0, 0)
        updateTabStyles()
        rebuildContent()
    }

    private fun updateTabStyles() {
        tabPersonal?.let { styleTab(it, currentTab == TAB_PERSONAL) }
        tabPopular?.let { styleTab(it, currentTab == TAB_POPULAR) }
    }

    private fun styleTab(tv: TextView, selected: Boolean) {
        tv.background = rounded(
            if (selected) ACCENT_DARK else CARD, 14,
            if (selected) ACCENT else BORDER, if (selected) 2 else 1
        )
        tv.setTextColor(if (selected) TEXT else MUTED)
    }

    private fun refresh() {
        folders = PersonalStore.load(this)
        updateStatus()
        updateTabStyles()
        rebuildContent()
    }

    private fun updateStatus() {
        var activeId = DnsStore.activeId(this)
        if (!AquaVpnService.isRunning() && activeId != null) {
            DnsStore.setActiveId(this, null)
            activeId = null
        }
        var activeName: String? = null
        var activePrimary: String? = null
        var activeSecondary: String? = null
        if (activeId != null) {
            for (f in folders) {
                for (t in f.tabs) {
                    for (s in t.servers) {
                        if (s.id == activeId) {
                            activeName = s.name
                            activePrimary = s.primary
                            activeSecondary = s.secondary
                        }
                    }
                }
            }
            if (activeName == null) {
                // Catalog server is active; find its name from cached catalog if possible.
                for (fi in Catalog.FOLDERS) {
                    val tabs = Catalog.tabsFor(this, fi.id)
                    for (t in tabs) {
                        for (s in t.servers) {
                            if (catalogServerId(fi.id, t.id, s.id) == activeId) {
                                activeName = s.name
                                activePrimary = s.primary
                                activeSecondary = s.secondary
                            }
                        }
                    }
                }
            }
        }
        if (activeId != null && AquaVpnService.isRunning()) {
            statusCard?.background = rounded(CARD_ACTIVE, 16, ACCENT, 2)
            statusTitle?.text = "Активен: " + (activeName ?: "DNS")
            val addr = if (activePrimary != null)
                "DNS: " + activePrimary + (if (activeSecondary != null) "  ·  $activeSecondary" else "")
            else
                "DNS изменён"
            statusDetails?.text = addr
            statusHint?.text = "Нажми на активный сервер ещё раз, чтобы отключить."
        } else {
            statusCard?.background = rounded(CARD, 16, BORDER, 1)
            statusTitle?.text = "DNS не изменён"
            statusDetails?.text = "Используется DNS-сервер вашей сети"
            statusHint?.text = "Нажми на любой сервер, чтобы включить его в один клик."
        }
    }

    private fun rebuildContent() {
        val sc = scroll ?: return
        val container = content ?: return
        val y = sc.scrollY
        container.removeAllViews()
        if (currentTab == TAB_PERSONAL) buildPersonalContent()
        else buildPopularContent()
        sc.post { sc.scrollTo(0, y) }
    }

    // ---------- Personal DNS tab ----------

    private fun buildPersonalContent() {
        val container = content ?: return
        val topRow = LinearLayout(this)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.gravity = Gravity.CENTER_VERTICAL
        topRow.layoutParams = lpMatchWrap(0, dp(6))

        val addFolder = outlinedButton("＋ Папка")
        addFolder.setOnClickListener { showAddFolderDialog() }
        topRow.addView(
            addFolder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val hint = tv("Твои папки и вкладки с DNS", 12f, MUTED, false)
        val hintLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        hintLp.marginStart = dp(12)
        hint.gravity = Gravity.END
        topRow.addView(hint, hintLp)
        container.addView(topRow)

        if (folders.isEmpty()) {
            val empty = tv("Пока нет папок. Нажми «＋ Папка», чтобы создать первую.", 13f, MUTED, false)
            empty.setPadding(dp(4), dp(14), dp(4), dp(14))
            container.addView(empty)
            return
        }

        for (folder in folders) {
            container.addView(buildFolderCard(folder))
        }
    }

    private fun buildFolderCard(folder: PersonalFolder): View {
        val expanded = expandedFolders.contains(folder.id)
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(15), dp(14), dp(15), dp(14))
        card.background = rounded(CARD, 16, if (expanded) ACCENT else BORDER, if (expanded) 2 else 1)
        card.layoutParams = lpMatchWrap(0, dp(10))

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.isClickable = true

        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        left.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )

        left.addView(tv(folder.name, 17f, TEXT, true))
        val summary = tv(summarizeTabs(folder.tabs), 12f, MUTED, false)
        summary.isSingleLine = true
        summary.ellipsize = TextUtils.TruncateAt.END
        summary.setPadding(0, dp(3), 0, 0)
        left.addView(summary)
        header.addView(left)

        val arrow = tv(if (expanded) "▾" else "▸", 19f, ACCENT, true)
        arrow.setPadding(dp(10), 0, 0, 0)
        header.addView(arrow)

        header.setOnClickListener {
            if (expanded) expandedFolders.remove(folder.id)
            else expandedFolders.add(folder.id)
            rebuildContent()
        }
        header.setOnLongClickListener {
            showFolderMenu(folder)
            true
        }
        card.addView(header)

        if (expanded) {
            for (tab in folder.tabs) {
                card.addView(buildPersonalTabView(folder, tab))
            }
            val addTab = outlinedButton("＋ Вкладка")
            val atLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            atLp.topMargin = dp(10)
            addTab.layoutParams = atLp
            addTab.setOnClickListener { showAddTabDialog(folder) }
            card.addView(addTab)
        }
        return card
    }

    private fun buildPersonalTabView(folder: PersonalFolder, tab: PersonalTab): View {
        val expanded = expandedTabs.contains(tab.id)
        val tabCard = LinearLayout(this)
        tabCard.orientation = LinearLayout.VERTICAL
        tabCard.setPadding(dp(12), dp(11), dp(12), dp(11))
        tabCard.background = rounded(CARD2, 13, if (expanded) BORDER else 0xFF2A1E40.toInt(), 1)
        tabCard.layoutParams = lpMatchWrap(dp(10), 0)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.isClickable = true

        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        left.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        left.addView(tv(tab.name, 15f, TEXT, true))
        if (tab.description.isNotEmpty()) {
            val desc = tv(tab.description, 12f, MUTED, false)
            desc.setPadding(0, dp(2), 0, 0)
            left.addView(desc)
        }
        header.addView(left)

        val delete = tv("✕", 15f, DANGER, true)
        delete.setPadding(dp(10), dp(4), dp(4), dp(4))
        delete.isClickable = true
        delete.setOnClickListener { confirmDeleteTab(folder, tab) }
        header.addView(delete)
        header.setOnClickListener {
            if (expanded) expandedTabs.remove(tab.id)
            else expandedTabs.add(tab.id)
            rebuildContent()
        }
        tabCard.addView(header)

        if (expanded) {
            if (tab.servers.isEmpty()) {
                val empty = tv("Нет DNS-серверов — добавь первый.", 12f, MUTED, false)
                empty.setPadding(0, dp(10), 0, 0)
                tabCard.addView(empty)
            } else {
                for (server in tab.servers) {
                    tabCard.addView(
                        buildServerRow(
                            server.id, server.name, server.primary, server.secondary, server.info,
                            true
                        ) { confirmDeleteServer(tab, server) }
                    )
                }
            }
            val addDns = outlinedButton("＋ Добавить DNS")
            val adLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            adLp.topMargin = dp(10)
            addDns.layoutParams = adLp
            addDns.setOnClickListener { showAddServerDialog(folder, tab) }
            tabCard.addView(addDns)
        }
        return tabCard
    }

    private fun buildServerRow(
        id: String,
        name: String,
        primary: String,
        secondary: String?,
        info: String,
        deletable: Boolean,
        onDelete: Runnable?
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
                if (active) CARD_ACTIVE else SERVER_BG, 12,
                if (active) ACCENT else BORDER, if (active) 2 else 1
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
        nameRow.addView(tv(name, 14f, if (active) ACCENT else TEXT, true))
        if (active) {
            val badge = tv("АКТИВЕН", 9f, 0xFF120D1C.toInt(), true)
            badge.background = rounded(ACCENT, 6, 0, 0)
            badge.setPadding(dp(6), dp(2), dp(6), dp(2))
            val blp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            blp.marginStart = dp(7)
            nameRow.addView(badge, blp)
        }
        left.addView(nameRow)

        val addr = primary + if (secondary != null && secondary.isNotEmpty()) "  ·  $secondary" else ""
        val addrView = tv(addr, 12f, if (active) ACCENT else MUTED, false)
        addrView.setPadding(0, dp(2), 0, 0)
        left.addView(addrView)
        row.addView(left)

        if (deletable) {
            val del = tv("✕", 15f, DANGER, true)
            del.gravity = Gravity.CENTER
            del.setPadding(dp(10), dp(8), dp(6), dp(8))
            del.isClickable = true
            del.setOnClickListener { onDelete?.run() }
            row.addView(del)
        } else {
            val indicator = tv(
                if (active) "✓" else "›", 19f,
                if (active) ACCENT else MUTED, false
            )
            indicator.gravity = Gravity.CENTER
            indicator.setPadding(dp(10), 0, dp(8), 0)
            row.addView(indicator)
        }
        return row
    }

    private fun summarizeTabs(tabs: List<PersonalTab>): String {
        if (tabs.isEmpty()) return "Пусто — нажми «＋ Вкладка»"
        if (tabs.size == 1) return shortenName(tabs[0].name)
        val first = shortenName(tabs[0].name)
        val second = shortenName(tabs[1].name)
        if (tabs.size == 2) return "$first, $second"
        return "$first, $second и ${tabs.size - 2} др."
    }

    private fun shortenName(name: String): String {
        if (name.length <= 18) return name
        return name.substring(0, 17) + "…"
    }

    private fun outlinedButton(text: String): TextView {
        val b = tv(text, 13f, ACCENT, true)
        b.gravity = Gravity.CENTER
        b.setPadding(dp(14), dp(10), dp(14), dp(10))
        b.background = RippleDrawable(
            ColorStateList.valueOf(0x33B266FF),
            rounded(0xFF1A1230.toInt(), 12, ACCENT_DARK, 1),
            null
        )
        b.isClickable = true
        b.isFocusable = true
        return b
    }

    // ---------- Popular DNS tab ----------

    private fun buildPopularContent() {
        val container = content ?: return
        val intro = tv(
            "Готовые подборки проверенных DNS. Сервера не хранятся в приложении — " +
                "открой папку и загрузи список из интернета.",
            12f, MUTED, false
        )
        intro.setLineSpacing(dp(2).toFloat(), 1f)
        intro.setPadding(dp(2), 0, dp(2), dp(6))
        container.addView(intro)

        val running = Catalog.isManualRunning()
        val refreshBtn = tv(
            if (running) "Обновление..." else "Обновить DNS-сервера сейчас",
            13f, ACCENT, true
        )
        refreshBtn.gravity = Gravity.CENTER
        refreshBtn.setPadding(dp(14), dp(11), dp(14), dp(11))
        refreshBtn.background = RippleDrawable(
            ColorStateList.valueOf(0x33B266FF),
            rounded(0xFF1A1230.toInt(), 12, ACCENT_DARK, 1),
            null
        )
        refreshBtn.isClickable = true
        refreshBtn.isFocusable = true
        refreshBtn.layoutParams = lpMatchWrap(0, dp(8))
        refreshBtn.setOnClickListener {
            if (Catalog.isManualRunning()) return@setOnClickListener
            Catalog.refreshNow(this) { refresh() }
            refresh()
        }
        container.addView(refreshBtn)

        val cached = Catalog.hasCache(this)
        val footerText = (if (cached)
            Catalog.formatTime(Catalog.cachedTime(this)) + "  |  Проверенные"
        else
            "Надо загрузить.  |  Проверенные") + "\n" + Catalog.UPDATE_NOTE

        for (info in Catalog.FOLDERS) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(15), dp(13), dp(15), dp(13))
            card.layoutParams = lpMatchWrap(0, dp(9))
            card.background = RippleDrawable(
                ColorStateList.valueOf(0x22B266FF),
                rounded(CARD, 15, BORDER, 1),
                null
            )
            card.isClickable = true
            card.isFocusable = true

            val titleRow = LinearLayout(this)
            titleRow.orientation = LinearLayout.HORIZONTAL
            titleRow.gravity = Gravity.CENTER_VERTICAL
            titleRow.addView(
                tv(info.name, 16f, TEXT, true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            titleRow.addView(tv("›", 20f, ACCENT, false))
            card.addView(titleRow)

            val desc = tv(info.description, 12f, MUTED, false)
            desc.setPadding(0, dp(3), 0, 0)
            card.addView(desc)

            val footer = tv(footerText, 11f, FOOTER_TEXT, false)
            footer.setPadding(0, dp(7), 0, 0)
            card.addView(footer)

            card.setOnClickListener {
                val i = Intent(this, PopularFolderActivity::class.java)
                i.putExtra(PopularFolderActivity.EXTRA_FOLDER_ID, info.id)
                i.putExtra(PopularFolderActivity.EXTRA_FOLDER_NAME, info.name)
                startActivity(i)
            }
            container.addView(card)
        }
    }

    // ---------- Activation ----------

    private fun onServerTap(id: String, name: String, primary: String, secondary: String?) {
        val activeId = DnsStore.activeId(this)
        if (AquaVpnService.isRunning() && id == activeId) {
            stopDns()
            return
        }
        val p = PendingActivation(id, name, primary, secondary)
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            pending = p
            startActivityForResult(prepare, REQ_VPN)
        } else {
            startDns(p)
        }
    }

    private fun startDns(p: PendingActivation) {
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
        info: String?
    ) {
        val active = AquaVpnService.isRunning() && id == DnsStore.activeId(this)
        val msg = StringBuilder()
        if (info != null && info.trim().isNotEmpty()) {
            msg.append(info.trim())
        } else {
            msg.append("Публичный DNS-сервер ").append(name).append(".")
        }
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

    // ---------- Personal dialogs ----------

    private fun makeInput(hint: String): EditText {
        val et = EditText(this)
        et.hint = hint
        et.inputType = InputType.TYPE_CLASS_TEXT
        et.setTextColor(TEXT)
        et.setHintTextColor(MUTED)
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        et.isSingleLine = true
        et.background = rounded(INPUT_BG, 12, INPUT_BORDER, 1)
        et.setPadding(dp(14), dp(11), dp(14), dp(11))
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(9)
        et.layoutParams = lp
        return et
    }

    private fun showAddFolderDialog() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(8), dp(22), dp(4))
        val nameInput = makeInput("Название папки (например, Игры)")
        box.addView(nameInput)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Новая папка")
            .setView(box)
            .setPositiveButton("Создать", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim()
                if (name.isEmpty()) {
                    nameInput.error = "Введите название"
                    return@setOnClickListener
                }
                val folder = PersonalFolder(PersonalStore.newId("f"), name)
                folders.add(folder)
                PersonalStore.save(this, folders)
                expandedFolders.add(folder.id)
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun showFolderMenu(folder: PersonalFolder) {
        AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setItems(arrayOf("Переименовать", "Удалить папку")) { _, which ->
                if (which == 0) showRenameFolderDialog(folder)
                else confirmDeleteFolder(folder)
            }
            .show()
    }

    private fun showRenameFolderDialog(folder: PersonalFolder) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(8), dp(22), dp(4))
        val input = makeInput("Название папки")
        input.setText(folder.name)
        box.addView(input)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Переименовать папку")
            .setView(box)
            .setPositiveButton("Сохранить", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    input.error = "Введите название"
                    return@setOnClickListener
                }
                folder.name = name
                PersonalStore.save(this, folders)
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun confirmDeleteFolder(folder: PersonalFolder) {
        AlertDialog.Builder(this)
            .setTitle("Удалить папку?")
            .setMessage("Папка «${folder.name}» и все её вкладки с DNS будут удалены.")
            .setPositiveButton("Удалить") { _, _ ->
                val activeId = DnsStore.activeId(this)
                if (AquaVpnService.isRunning() && isPersonalServerInFolder(folder, activeId)) stopDns()
                folders.remove(folder)
                expandedFolders.remove(folder.id)
                PersonalStore.save(this, folders)
                refresh()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun isPersonalServerInFolder(folder: PersonalFolder, serverId: String?): Boolean {
        if (serverId == null) return false
        for (t in folder.tabs) {
            for (s in t.servers) {
                if (s.id == serverId) return true
            }
        }
        return false
    }

    private fun showAddTabDialog(folder: PersonalFolder) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(8), dp(22), dp(4))
        val nameInput = makeInput("Название вкладки (например, Brawl Stars)")
        val descInput = makeInput("Описание (необязательно)")
        box.addView(nameInput)
        box.addView(descInput)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Новая вкладка")
            .setView(box)
            .setPositiveButton("Создать", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim()
                val desc = descInput.text.toString().trim()
                if (name.isEmpty()) {
                    nameInput.error = "Введите название"
                    return@setOnClickListener
                }
                val tab = PersonalTab(PersonalStore.newId("t"), name, desc)
                folder.tabs.add(tab)
                PersonalStore.save(this, folders)
                expandedFolders.add(folder.id)
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun confirmDeleteTab(folder: PersonalFolder, tab: PersonalTab) {
        AlertDialog.Builder(this)
            .setTitle("Удалить вкладку?")
            .setMessage("Вкладка «${tab.name}» и её DNS-серверы будут удалены.")
            .setPositiveButton("Удалить") { _, _ ->
                val activeId = DnsStore.activeId(this)
                if (AquaVpnService.isRunning() && isPersonalServerInTab(tab, activeId)) stopDns()
                folder.tabs.remove(tab)
                expandedTabs.remove(tab.id)
                PersonalStore.save(this, folders)
                refresh()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun isPersonalServerInTab(tab: PersonalTab, serverId: String?): Boolean {
        if (serverId == null) return false
        for (s in tab.servers) {
            if (s.id == serverId) return true
        }
        return false
    }

    private fun showAddServerDialog(folder: PersonalFolder, tab: PersonalTab) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(22), dp(8), dp(22), dp(4))
        val nameInput = makeInput("Название (например, Мой DNS)")
        val primaryInput = makeInput("Основной DNS (1.1.1.1 или dns.example.com)")
        val secondaryInput = makeInput("Дополнительный DNS (необязательно)")
        val infoInput = makeInput("Что делает сервер (необязательно)")
        box.addView(nameInput)
        box.addView(primaryInput)
        box.addView(secondaryInput)
        box.addView(infoInput)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Новый DNS-сервер")
            .setView(box)
            .setPositiveButton("Сохранить", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim()
                val primary = primaryInput.text.toString().trim()
                var secondary = secondaryInput.text.toString().trim()
                val info = infoInput.text.toString().trim()
                nameInput.error = null
                primaryInput.error = null
                secondaryInput.error = null
                if (name.isEmpty()) {
                    nameInput.error = "Введите название"
                    return@setOnClickListener
                }
                if (!DnsStore.isValidHost(primary)) {
                    primaryInput.error = "Некорректный IP или домен"
                    return@setOnClickListener
                }
                if (secondary.isNotEmpty() && !DnsStore.isValidHost(secondary)) {
                    secondaryInput.error = "Некорректный IP или домен"
                    return@setOnClickListener
                }
                if (secondary == primary) secondary = ""
                val server = PersonalServer(
                    PersonalStore.newId("s"), name, primary,
                    if (secondary.isEmpty()) null else secondary,
                    if (info.isEmpty()) "Ваш DNS-сервер $name ($primary)." else info
                )
                tab.servers.add(server)
                PersonalStore.save(this, folders)
                expandedFolders.add(folder.id)
                expandedTabs.add(tab.id)
                dialog.dismiss()
                refresh()
                Toast.makeText(this, "DNS «$name» добавлен", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun confirmDeleteServer(tab: PersonalTab, server: PersonalServer) {
        AlertDialog.Builder(this)
            .setTitle("Удалить DNS?")
            .setMessage("Сервер «${server.name}» будет удалён.")
            .setPositiveButton("Удалить") { _, _ ->
                if (AquaVpnService.isRunning() && server.id == DnsStore.activeId(this)) stopDns()
                tab.servers.remove(server)
                PersonalStore.save(this, folders)
                refresh()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    companion object {
        private const val REQ_VPN = 101
        private const val REQ_NOTIFICATIONS = 102
        private const val TAB_PERSONAL = 0
        private const val TAB_POPULAR = 1

        // Dynamic palette (set by Theme.apply)
        var BG = 0
        var CARD = 0
        var CARD2 = 0
        var SERVER_BG = 0
        var CARD_ACTIVE = 0
        var BORDER = 0
        var ACCENT = 0
        var ACCENT_DARK = 0
        var TEXT = 0
        var MUTED = 0
        var FOOTER_TEXT = 0
        var DANGER = 0
        var INPUT_BG = 0
        var INPUT_BORDER = 0

        fun catalogServerId(folderId: String, tabId: String, serverId: String): String =
            "cat_${folderId}_${tabId}_$serverId"
    }
}
