package com.trapwatch;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Shared report sync through the Supabase Data API (REST).
 * Pushes local reports up and pulls fresh reports from other phones every few seconds.
 * When the build has no backend URL or key, sync stays off and the app is local only.
 */
public class Sync {

    private static final long EVERY_S = 4L;
    /** Reports older than this are not fetched (except ALPR cameras, which stay a year). */
    private static final long WINDOW_MS = 24L * 60 * 60 * 1000;
    private static final int MAX_FETCH = 1000;

    public interface Listener {
        void onReportsChanged();
    }

    private static Sync instance;

    private final Context ctx;
    private final Store store;
    private final String tableUrl;
    private final String key;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService pool = Executors.newScheduledThreadPool(2);
    private final Set<String> pushing = Collections.synchronizedSet(new HashSet<String>());
    private Listener listener;
    private boolean started;

    private Sync(Context c, Store store) {
        this.ctx = c.getApplicationContext();
        this.store = store;
        String base = BuildConfig.SUPABASE_URL == null ? "" : BuildConfig.SUPABASE_URL.trim();
        String k = BuildConfig.SUPABASE_KEY == null ? "" : BuildConfig.SUPABASE_KEY.trim();
        if (base.length() > 0 && k.length() > 0) {
            while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            if (!base.startsWith("http")) base = "https://" + base;
            tableUrl = base + "/rest/v1/reports";
            key = k;
        } else {
            tableUrl = null;
            key = "";
        }
    }

    public static synchronized Sync get(Context c, Store store) {
        if (instance == null) instance = new Sync(c, store);
        return instance;
    }

    /** True when a backend is configured in this build. */
    public boolean enabled() {
        return tableUrl != null;
    }

    public void start(Listener l) {
        listener = l;
        if (!enabled() || started) return;
        started = true;
        pool.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                cycle();
            }
        }, 1, EVERY_S, TimeUnit.SECONDS);
    }

    /** Upload a report the user just filed. Safe to call when sync is off. */
    public void push(final Report r) {
        if (!enabled() || r == null) return;
        if (!pushing.add(r.id)) return;
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (post(r)) markSynced(r);
                } finally {
                    pushing.remove(r.id);
                }
            }
        });
    }

    private void markSynced(final Report r) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                r.synced = true;
                store.save();
            }
        });
    }

    private void cycle() {
        // Retry any local reports that have not reached the server yet.
        ui.post(new Runnable() {
            @Override
            public void run() {
                for (Report r : store.reports) {
                    if (r.id != null && r.id.startsWith("u") && !r.synced) push(r);
                }
            }
        });
        final ArrayList<Report> remote = pull();
        if (remote == null || remote.isEmpty()) return;
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (store.mergeRemote(remote) && listener != null) {
                    listener.onReportsChanged();
                }
            }
        });
    }

    private HttpURLConnection open(String spec, String bearer) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(spec).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("apikey", key);
        // Signed-in users send their JWT so the database knows who they are.
        // Legacy anon keys are JWTs and also work in the Authorization header.
        // New publishable keys go in apikey only.
        if (bearer != null && bearer.length() > 0) {
            conn.setRequestProperty("Authorization", "Bearer " + bearer);
        } else if (key.startsWith("eyJ")) {
            conn.setRequestProperty("Authorization", "Bearer " + key);
        }
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "TrapWatch/1.6 (Android app)");
        return conn;
    }

    private boolean post(Report r) {
        String token = null;
        Auth auth = Auth.get(ctx);
        boolean attributed = auth.signedIn() && r.author != null
                && r.author.length() > 0 && r.author.equals(auth.email());
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attributed) {
                token = auth.token();
                if (token == null || token.length() == 0) attributed = false;
            }
            HttpURLConnection conn = null;
            try {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("type", r.type);
                o.put("lat", r.lat);
                o.put("lon", r.lon);
                o.put("ts", r.ts);
                o.put("note", r.note == null ? "" : r.note);
                if (attributed) {
                    o.put("user_id", auth.userId());
                    o.put("author", r.author);
                } else {
                    o.put("author", "");
                }
                conn = open(tableUrl, attributed ? token : null);
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("Prefer", "return=minimal");
                OutputStream out = conn.getOutputStream();
                out.write(o.toString().getBytes("UTF-8"));
                out.close();
                int code = conn.getResponseCode();
                if (code == 401 && attributed && attempt == 0) {
                    // Token may have expired. Refresh it and try one more time.
                    String fresh = auth.refreshBlocking();
                    if (fresh != null && fresh.length() > 0) continue;
                    return false;
                }
                return code == 200 || code == 201 || code == 204 || code == 409;
            } catch (Exception e) {
                return false;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return false;
    }

    private ArrayList<Report> pull() {
        HttpURLConnection conn = null;
        try {
            long cutoff = System.currentTimeMillis() - WINDOW_MS;
            String filter = "(ts.gte." + cutoff + ",type.eq.2)";
            String q = "?select=id,type,lat,lon,ts,note,author"
                    + "&or=" + URLEncoder.encode(filter, "UTF-8")
                    + "&order=ts.desc&limit=" + MAX_FETCH;
            conn = open(tableUrl + q, null);
            if (conn.getResponseCode() != 200) return null;
            String body = read(conn.getInputStream());
            JSONArray arr = new JSONArray(body);
            ArrayList<Report> out = new ArrayList<Report>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Report r = new Report();
                r.id = o.optString("id", "");
                r.type = o.optInt("type", -1);
                r.lat = o.optDouble("lat", Double.NaN);
                r.lon = o.optDouble("lon", Double.NaN);
                r.ts = o.optLong("ts", 0L);
                r.note = o.optString("note", "");
                r.author = o.optString("author", "");
                r.synced = true;
                if (r.id.length() == 0 || r.type < 0 || r.type > 5) continue;
                if (Double.isNaN(r.lat) || Double.isNaN(r.lon)) continue;
                if (r.lat < -90 || r.lat > 90 || r.lon < -180 || r.lon > 180) continue;
                if (r.ts <= 0) continue;
                out.add(r);
            }
            return out;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }
}
