package com.aqu4ek.aquabypass;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

final class CatalogFolderInfo {
    final String id;
    final String name;
    final String description;

    CatalogFolderInfo(String id, String name, String description) {
        this.id = id;
        this.name = name;
        this.description = description;
    }
}

final class CatalogServer {
    String id;
    String name;
    String primary;
    String secondary;
    String info;
    int popularity;
}

final class CatalogTab {
    String id;
    String name;
    String description;
    int popularity;
    final List<CatalogServer> servers = new ArrayList<>();
}

final class Catalog {
    static final String URL = "https://raw.githubusercontent.com/aqu4ek/AquaBypass/main/catalog.json";
    static final String UPDATE_NOTE = "Обновляются каждый день в 4:00 МСК";

    private static final long MSK_OFFSET_MS = 3L * 60 * 60 * 1000;
    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final AtomicBoolean autoRunning = new AtomicBoolean(false);
    private static final AtomicBoolean manualRunning = new AtomicBoolean(false);

    private static final String PREFS = "aqua_catalog";
    private static final String KEY_RAW = "catalog_raw";
    private static final String KEY_TIME = "catalog_time";

    static final CatalogFolderInfo[] FOLDERS = new CatalogFolderInfo[]{
        new CatalogFolderInfo("games", "Игровые", "DNS для онлайн-игр: быстрый поиск матчей и стабильное соединение"),
        new CatalogFolderInfo("browsers", "Браузерные", "DNS для браузеров: быстрая загрузка сайтов"),
        new CatalogFolderInfo("ai", "Нейросети", "DNS для нейросетей и AI-сервисов: ChatGPT, Gemini, Claude, Copilot, Grok и других"),
        new CatalogFolderInfo("ads", "Без рекламы", "DNS с блокировкой рекламы и трекеров"),
        new CatalogFolderInfo("privacy", "Приватность", "Приватные резолверы без лишних логов"),
        new CatalogFolderInfo("bypass", "Обход блокировок", "DNS для доступа к сайтам при блокировках провайдера"),
        new CatalogFolderInfo("messengers", "Мессенджеры", "DNS для стабильной работы мессенджеров и соцсетей"),
        new CatalogFolderInfo("streaming", "Стриминг", "Стриминг — это онлайн-видео, музыка и трансляции: DNS для YouTube, Twitch, Netflix, Spotify и Кинопоиска"),
        new CatalogFolderInfo("downloads", "Торренты и загрузки", "DNS для торрентов, облака и больших загрузок"),
        new CatalogFolderInfo("other", "Разные", "Универсальные, быстрые и резервные DNS-серверы")
    };

    private Catalog() {
    }

    static CatalogFolderInfo folderInfo(String id) {
        for (CatalogFolderInfo f : FOLDERS) {
            if (f.id.equals(id)) return f;
        }
        return null;
    }

    static String cachedRaw(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RAW, null);
    }

    static long cachedTime(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_TIME, 0L);
    }

    static boolean hasCache(Context context) {
        String raw = cachedRaw(context);
        return raw != null && !raw.isEmpty();
    }

    /**
     * True when the cached catalog was downloaded before the most recent 4:00 MSK,
     * so it should be refreshed in the background.
     */
    static boolean isStale(Context context) {
        if (!hasCache(context)) return false;
        long mskNow = System.currentTimeMillis() + MSK_OFFSET_MS;
        long dayStart = (mskNow / DAY_MS) * DAY_MS;
        long last4amMsk = dayStart + 4 * 60 * 60 * 1000L;
        long threshold = last4amMsk - MSK_OFFSET_MS;
        return cachedTime(context) < threshold;
    }

    /**
     * Starts a silent background refresh if the cache is stale. onDone runs on the
     * calling thread's looper (call from UI thread) when the refresh finishes.
     */
    static void autoRefreshIfNeeded(final Context context, final Runnable onDone) {
        if (!isStale(context)) return;
        if (!autoRunning.compareAndSet(false, true)) return;
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            boolean changed = false;
            try {
                download(app);
                changed = true;
            } catch (Exception ignored) {
            } finally {
                autoRunning.set(false);
            }
            if (changed && onDone != null) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(onDone);
            }
        }, "aquabypass-catalog-auto").start();
    }

    static boolean isManualRunning() {
        return manualRunning.get();
    }

    /**
     * Immediate refresh triggered by the user: shows "Обновление DNS-серверов" in the
     * notification shade, downloads the catalog, hides the notification and calls onDone
     * on the main thread.
     */
    static void refreshNow(final Context context, final Runnable onDone) {
        if (!manualRunning.compareAndSet(false, true)) return;
        final Context app = context.getApplicationContext();
        CatalogNotify.show(app);
        new Thread(() -> {
            try {
                download(app);
            } catch (Exception ignored) {
            } finally {
                manualRunning.set(false);
                CatalogNotify.cancel(app);
            }
            if (onDone != null) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(onDone);
            }
        }, "aquabypass-catalog-manual").start();
    }

    static String formatTime(long millis) {
        if (millis <= 0) return "";
        return new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(new Date(millis));
    }

    /** Downloads and validates the catalog. Must be called from a background thread. */
    static String download(Context context) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "AquaBypass/1.1");
            conn.setRequestProperty("Accept", "application/json");
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 1024 * 1024) throw new IOException("Слишком большой ответ");
                out.write(buf, 0, n);
            }
            in.close();
            String raw = out.toString(StandardCharsets.UTF_8.name());
            JSONObject root = new JSONObject(raw);
            JSONArray folders = root.optJSONArray("folders");
            if (folders == null || folders.length() == 0) {
                throw new IOException("Некорректный формат каталога");
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RAW, raw)
                .putLong(KEY_TIME, System.currentTimeMillis())
                .apply();
            return raw;
        } catch (Exception e) {
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(e.getMessage() == null ? "Ошибка загрузки" : e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Parses cached catalog and returns tabs of a folder sorted by popularity (desc). */
    static List<CatalogTab> tabsFor(Context context, String folderId) {
        List<CatalogTab> result = new ArrayList<>();
        String raw = cachedRaw(context);
        if (raw == null) return result;
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray folders = root.optJSONArray("folders");
            if (folders == null) return result;
            for (int i = 0; i < folders.length(); i++) {
                JSONObject fo = folders.optJSONObject(i);
                if (fo == null) continue;
                if (!folderId.equals(fo.optString("id"))) continue;
                JSONArray tabs = fo.optJSONArray("tabs");
                if (tabs == null) continue;
                for (int j = 0; j < tabs.length(); j++) {
                    JSONObject to = tabs.optJSONObject(j);
                    if (to == null) continue;
                    String tid = to.optString("id");
                    String tname = to.optString("name");
                    if (tid.isEmpty() || tname.isEmpty()) continue;
                    CatalogTab tab = new CatalogTab();
                    tab.id = tid;
                    tab.name = tname;
                    tab.description = to.optString("description");
                    tab.popularity = to.optInt("popularity", 0);
                    JSONArray servers = to.optJSONArray("servers");
                    if (servers != null) {
                        for (int k = 0; k < servers.length(); k++) {
                            JSONObject so = servers.optJSONObject(k);
                            if (so == null) continue;
                            String sid = so.optString("id");
                            String sname = so.optString("name");
                            String primary = so.optString("primary");
                            if (sid.isEmpty() || sname.isEmpty() || !DnsStore.isValidHost(primary)) continue;
                            CatalogServer server = new CatalogServer();
                            server.id = sid;
                            server.name = sname;
                            server.primary = primary.trim();
                            String secondary = so.optString("secondary");
                            server.secondary = secondary.trim().isEmpty() ? null : secondary.trim();
                            server.info = so.optString("info");
                            server.popularity = so.optInt("popularity", 0);
                            tab.servers.add(server);
                        }
                    }
                    Collections.sort(tab.servers, new Comparator<CatalogServer>() {
                        @Override
                        public int compare(CatalogServer a, CatalogServer b) {
                            return Integer.compare(b.popularity, a.popularity);
                        }
                    });
                    result.add(tab);
                }
                break;
            }
        } catch (Exception ignored) {
        }
        Collections.sort(result, new Comparator<CatalogTab>() {
            @Override
            public int compare(CatalogTab a, CatalogTab b) {
                return Integer.compare(b.popularity, a.popularity);
            }
        });
        return result;
    }

    static List<CatalogTab> filter(List<CatalogTab> tabs, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return tabs;
        List<CatalogTab> result = new ArrayList<>();
        for (CatalogTab tab : tabs) {
            boolean match = tab.name.toLowerCase(Locale.ROOT).contains(q)
                || tab.description.toLowerCase(Locale.ROOT).contains(q);
            if (!match) {
                for (CatalogServer s : tab.servers) {
                    if (s.name.toLowerCase(Locale.ROOT).contains(q)
                        || s.primary.toLowerCase(Locale.ROOT).contains(q)) {
                        match = true;
                        break;
                    }
                }
            }
            if (match) result.add(tab);
        }
        return result;
    }
}
