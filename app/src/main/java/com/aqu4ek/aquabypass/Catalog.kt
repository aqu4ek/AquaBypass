package com.aqu4ek.aquabypass

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class CatalogFolderInfo(
    val id: String,
    val name: String,
    val description: String
)

class CatalogServer {
    var id: String = ""
    var name: String = ""
    var primary: String = ""
    var secondary: String? = null
    var info: String = ""
    var popularity: Int = 0
}

class CatalogTab {
    var id: String = ""
    var name: String = ""
    var description: String = ""
    var popularity: Int = 0
    val servers: MutableList<CatalogServer> = ArrayList()
}

object Catalog {
    const val URL = "https://raw.githubusercontent.com/aqu4ek/AquaBypass/main/catalog.json"
    const val UPDATE_NOTE = "Обновляются каждый день в 4:00 МСК"

    private const val MSK_OFFSET_MS = 3L * 60 * 60 * 1000
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private val autoRunning = AtomicBoolean(false)
    private val manualRunning = AtomicBoolean(false)

    private const val PREFS = "aqua_catalog"
    private const val KEY_RAW = "catalog_raw"
    private const val KEY_TIME = "catalog_time"

    val FOLDERS = arrayOf(
        CatalogFolderInfo("games", "Игровые", "DNS для онлайн-игр: быстрый поиск матчей и стабильное соединение"),
        CatalogFolderInfo("browsers", "Браузерные", "DNS для браузеров: быстрая загрузка сайтов"),
        CatalogFolderInfo("ai", "Нейросети", "DNS для нейросетей и AI-сервисов: ChatGPT, Gemini, Claude, Copilot, Grok и других"),
        CatalogFolderInfo("ads", "Без рекламы", "DNS с блокировкой рекламы и трекеров"),
        CatalogFolderInfo("privacy", "Приватность", "Приватные резолверы без лишних логов"),
        CatalogFolderInfo("bypass", "Обход блокировок", "DNS для доступа к сайтам при блокировках провайдера"),
        CatalogFolderInfo("messengers", "Мессенджеры", "DNS для стабильной работы мессенджеров и соцсетей"),
        CatalogFolderInfo("streaming", "Стриминг", "Стриминг — это онлайн-видео, музыка и трансляции: DNS для YouTube, Twitch, Netflix, Spotify и Кинопоиска"),
        CatalogFolderInfo("downloads", "Торренты и загрузки", "DNS для торрентов, облака и больших загрузок"),
        CatalogFolderInfo("other", "Разные", "Универсальные, быстрые и резервные DNS-серверы")
    )

    fun folderInfo(id: String): CatalogFolderInfo? = FOLDERS.firstOrNull { it.id == id }

    fun cachedRaw(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RAW, null)

    fun cachedTime(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_TIME, 0L)

    fun hasCache(context: Context): Boolean {
        val raw = cachedRaw(context)
        return !raw.isNullOrEmpty()
    }

    /**
     * True when the cached catalog was downloaded before the most recent 4:00 MSK,
     * so it should be refreshed in the background.
     */
    fun isStale(context: Context): Boolean {
        if (!hasCache(context)) return false
        val mskNow = System.currentTimeMillis() + MSK_OFFSET_MS
        val dayStart = (mskNow / DAY_MS) * DAY_MS
        val last4amMsk = dayStart + 4 * 60 * 60 * 1000L
        val threshold = last4amMsk - MSK_OFFSET_MS
        return cachedTime(context) < threshold
    }

    /**
     * Starts a silent background refresh if the cache is stale. onDone runs on the
     * calling thread's looper (call from UI thread) when the refresh finishes.
     */
    fun autoRefreshIfNeeded(context: Context, onDone: Runnable?) {
        if (!isStale(context)) return
        if (!autoRunning.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread({
            var changed = false
            try {
                download(app)
                changed = true
            } catch (_: Exception) {
            } finally {
                autoRunning.set(false)
            }
            if (changed && onDone != null) {
                Handler(Looper.getMainLooper()).post(onDone)
            }
        }, "aquabypass-catalog-auto").start()
    }

    fun isManualRunning(): Boolean = manualRunning.get()

    /**
     * Immediate refresh triggered by the user: shows "Обновление DNS-серверов" in the
     * notification shade, downloads the catalog, hides the notification and calls onDone
     * on the main thread.
     */
    fun refreshNow(context: Context, onDone: Runnable?) {
        if (!manualRunning.compareAndSet(false, true)) return
        val app = context.applicationContext
        CatalogNotify.show(app)
        Thread({
            try {
                download(app)
            } catch (_: Exception) {
            } finally {
                manualRunning.set(false)
                CatalogNotify.cancel(app)
            }
            if (onDone != null) {
                Handler(Looper.getMainLooper()).post(onDone)
            }
        }, "aquabypass-catalog-manual").start()
    }

    fun formatTime(millis: Long): String {
        if (millis <= 0) return ""
        return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(millis))
    }

    /** Downloads and validates the catalog. Must be called from a background thread. */
    fun download(context: Context): String {
        var conn: HttpURLConnection? = null
        try {
            val url = java.net.URL(URL)
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "AquaBypass/1.1")
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP $code")
            }
            val input = conn.inputStream
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > 1024 * 1024) throw IOException("Слишком большой ответ")
                out.write(buf, 0, n)
            }
            input.close()
            val raw = out.toString(StandardCharsets.UTF_8.name())
            val root = JSONObject(raw)
            val folders = root.optJSONArray("folders")
            if (folders == null || folders.length() == 0) {
                throw IOException("Некорректный формат каталога")
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RAW, raw)
                .putLong(KEY_TIME, System.currentTimeMillis())
                .apply()
            return raw
        } catch (e: Exception) {
            if (e is IOException) throw e
            throw IOException(e.message ?: "Ошибка загрузки")
        } finally {
            conn?.disconnect()
        }
    }

    /** Parses cached catalog and returns tabs of a folder sorted by popularity (desc). */
    fun tabsFor(context: Context, folderId: String): List<CatalogTab> {
        val result = ArrayList<CatalogTab>()
        val raw = cachedRaw(context) ?: return result
        try {
            val root = JSONObject(raw)
            val folders = root.optJSONArray("folders") ?: return result
            for (i in 0 until folders.length()) {
                val fo = folders.optJSONObject(i) ?: continue
                if (folderId != fo.optString("id")) continue
                val tabs = fo.optJSONArray("tabs") ?: continue
                for (j in 0 until tabs.length()) {
                    val to = tabs.optJSONObject(j) ?: continue
                    val tid = to.optString("id")
                    val tname = to.optString("name")
                    if (tid.isEmpty() || tname.isEmpty()) continue
                    val tab = CatalogTab()
                    tab.id = tid
                    tab.name = tname
                    tab.description = to.optString("description")
                    tab.popularity = to.optInt("popularity", 0)
                    val servers = to.optJSONArray("servers")
                    if (servers != null) {
                        for (k in 0 until servers.length()) {
                            val so = servers.optJSONObject(k) ?: continue
                            val sid = so.optString("id")
                            val sname = so.optString("name")
                            val primary = so.optString("primary")
                            if (sid.isEmpty() || sname.isEmpty() || !DnsStore.isValidHost(primary)) continue
                            val server = CatalogServer()
                            server.id = sid
                            server.name = sname
                            server.primary = primary.trim()
                            val secondary = so.optString("secondary")
                            server.secondary = if (secondary.trim().isEmpty()) null else secondary.trim()
                            server.info = so.optString("info")
                            server.popularity = so.optInt("popularity", 0)
                            tab.servers.add(server)
                        }
                    }
                    tab.servers.sortWith(Comparator { a, b -> Integer.compare(b.popularity, a.popularity) })
                    result.add(tab)
                }
                break
            }
        } catch (_: Exception) {
        }
        result.sortWith(Comparator { a, b -> Integer.compare(b.popularity, a.popularity) })
        return result
    }

    fun filter(tabs: List<CatalogTab>, query: String?): List<CatalogTab> {
        val q = (query ?: "").trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return tabs
        val result = ArrayList<CatalogTab>()
        for (tab in tabs) {
            var match = tab.name.lowercase(Locale.ROOT).contains(q) ||
                tab.description.lowercase(Locale.ROOT).contains(q)
            if (!match) {
                for (s in tab.servers) {
                    if (s.name.lowercase(Locale.ROOT).contains(q) ||
                        s.primary.lowercase(Locale.ROOT).contains(q)
                    ) {
                        match = true
                        break
                    }
                }
            }
            if (match) result.add(tab)
        }
        return result
    }
}
