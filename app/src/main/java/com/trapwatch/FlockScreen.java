package com.trapwatch;

import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Flock / ALPR camera viewer.
 * Lists nearby license plate reader locations from FlockLocations.com and TrapWatch reports.
 * Shows locations only: live camera video and plate reads are not public.
 */
public class FlockScreen extends LinearLayout {

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final double RADIUS_M = 10000.0;
    private static final int MAX_ROWS = 50;

    private static class Cam {
        double lat;
        double lon;
        boolean confirmed;
        String since = "";
    }

    private final MainActivity act;
    private final Store store;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final LinearLayout list;
    private final TextView status;
    private final TextView refreshBtn;
    private final ArrayList<Cam> cams = new ArrayList<Cam>();
    private boolean loading;
    private boolean loaded;
    private boolean failed;
    private boolean active;
    private int gpsTries;
    private boolean truncated;
    private long fetchedAt;
    private double fetchedLat, fetchedLon;

    private final Runnable waitGps = new Runnable() {
        @Override
        public void run() {
            if (!active || loading || loaded) return;
            if (act.st.hasFix) {
                load();
                return;
            }
            if (++gpsTries < 20) {
                ui.postDelayed(this, 1000);
            } else {
                status.setText("No GPS fix yet. Tap REFRESH when GPS is ready.");
            }
        }
    };

    public FlockScreen(MainActivity a) {
        super(a);
        act = a;
        store = Store.get(a);
        setOrientation(VERTICAL);
        setBackgroundColor(C.BG);
        setPadding(dpx(16), dpx(14), dpx(16), 0);

        LinearLayout headRow = new LinearLayout(a);
        headRow.setOrientation(HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(a);
        title.setText("FLOCK / ALPR CAMERAS");
        title.setTextColor(C.TEXT);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.1f);
        headRow.addView(title, new LinearLayout.LayoutParams(0, WC, 1f));

        refreshBtn = new TextView(a);
        refreshBtn.setText("REFRESH");
        refreshBtn.setGravity(Gravity.CENTER);
        refreshBtn.setTextSize(10);
        refreshBtn.setTextColor(C.CYAN);
        refreshBtn.setTypeface(Typeface.DEFAULT_BOLD);
        refreshBtn.setLetterSpacing(0.08f);
        refreshBtn.setPadding(dpx(12), dpx(7), dpx(12), dpx(7));
        refreshBtn.setBackground(Util.round(C.PANEL2, C.LINE, dpx(8)));
        refreshBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!loading) {
                    loaded = false;
                    load();
                }
            }
        });
        headRow.addView(refreshBtn, new LinearLayout.LayoutParams(WC, WC));
        addView(headRow, new LinearLayout.LayoutParams(MP, WC));

        TextView sub = new TextView(a);
        sub.setText("Flock Safety and other license plate cameras near you. "
                + "Shows locations only, not live video.");
        sub.setTextColor(C.DIM);
        sub.setTextSize(11);
        sub.setPadding(0, dpx(4), 0, dpx(8));
        addView(sub);

        status = new TextView(a);
        status.setText("Open this tab to load cameras near you.");
        status.setTextColor(C.DIM);
        status.setTextSize(9);
        status.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        status.setPadding(0, 0, 0, dpx(6));
        addView(status);

        ScrollView scroll = new ScrollView(a);
        scroll.setClipToPadding(false);
        list = new LinearLayout(a);
        list.setOrientation(VERTICAL);
        list.setPadding(0, dpx(4), 0, dpx(18));
        scroll.addView(list, new LinearLayout.LayoutParams(MP, WC));
        addView(scroll, new LinearLayout.LayoutParams(MP, 0, 1f));
    }

    private int dpx(float v) {
        return Math.round(Util.dp(getContext(), v));
    }

    /** Called when this tab becomes visible. */
    public void onShown() {
        active = true;
        if (loading) return;
        if (loaded) {
            long age = System.currentTimeMillis() - fetchedAt;
            double moved = act.st.hasFix && !act.st.demo
                    ? Util.dist(act.st.lat, act.st.lon, fetchedLat, fetchedLon) : 0;
            if (age > 10L * 60 * 1000 || moved > 3000) {
                load();
            } else {
                populate();
            }
            return;
        }
        ui.removeCallbacks(waitGps);
        gpsTries = 0;
        load();
    }

    public void onHidden() {
        active = false;
        ui.removeCallbacks(waitGps);
    }

    private void load() {
        if (loading) return;
        if (!act.st.hasFix) {
            status.setText("Waiting for GPS fix\u2026");
            if (active) ui.postDelayed(waitGps, 1000);
            return;
        }
        ui.removeCallbacks(waitGps);
        loading = true;
        failed = false;
        refreshBtn.setAlpha(0.4f);
        status.setText(act.st.demo ? "Loading cameras near the demo location\u2026"
                : "Loading cameras within 10 km\u2026");
        populate();
        final double lat = act.st.lat;
        final double lon = act.st.lon;
        pool.execute(new Runnable() {
            @Override
            public void run() {
                ArrayList<Cam> found = null;
                boolean full = false;
                try {
                    double dLat = RADIUS_M / 111320.0;
                    double cos = Math.cos(Math.toRadians(lat));
                    if (cos < 0.05) cos = 0.05;
                    double dLon = RADIUS_M / (111320.0 * cos);
                    double minLat = Math.max(-90.0, lat - dLat);
                    double maxLat = Math.min(90.0, lat + dLat);
                    double minLng = Math.max(-180.0, lon - dLon);
                    double maxLng = Math.min(180.0, lon + dLon);
                    String spec = String.format(Locale.US,
                            "https://flocklocations.com/api/cameras/map"
                                    + "?minLat=%.6f&maxLat=%.6f&minLng=%.6f&maxLng=%.6f"
                                    + "&zoom=15&limit=1000",
                            minLat, maxLat, minLng, maxLng);
                    JSONArray arr = new JSONArray(get(spec));
                    full = arr.length() >= 1000;
                    found = new ArrayList<Cam>();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null || !"pin".equals(o.optString("type", ""))) continue;
                        double cLat = o.optDouble("lat", Double.NaN);
                        double cLng = o.optDouble("lng", Double.NaN);
                        if (Double.isNaN(cLat) || Double.isNaN(cLng)) continue;
                        if (cLat < -90 || cLat > 90 || cLng < -180 || cLng > 180) continue;
                        // The API box is a square. Keep only cameras inside the 10 km circle.
                        if (Util.dist(lat, lon, cLat, cLng) > RADIUS_M) continue;
                        Cam c = new Cam();
                        c.lat = cLat;
                        c.lon = cLng;
                        c.confirmed = o.optBoolean("confirmed", false);
                        String rep = o.optString("reportedAt", "");
                        c.since = rep.length() >= 10 ? rep.substring(0, 10) : "";
                        found.add(c);
                    }
                } catch (Exception e) {
                    found = null;
                }
                final ArrayList<Cam> res = found;
                final boolean apiFull = full;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        loading = false;
                        refreshBtn.setAlpha(1f);
                        if (res == null) {
                            failed = true;
                            status.setText("Could not load cameras. Check internet, then tap REFRESH.");
                            if (active) populate();
                            return;
                        }
                        loaded = true;
                        failed = false;
                        truncated = apiFull;
                        fetchedAt = System.currentTimeMillis();
                        fetchedLat = lat;
                        fetchedLon = lon;
                        cams.clear();
                        cams.addAll(res);
                        if (active) populate();
                    }
                });
            }
        });
    }

    private void populate() {
        list.removeAllViews();
        final double baseLat = act.st.lat;
        final double baseLon = act.st.lon;
        long now = System.currentTimeMillis();

        // TrapWatch ALPR reports near the user.
        final ArrayList<Report> rep = new ArrayList<Report>();
        for (Report r : store.reports) {
            if (r.type == Report.ALPR && r.fresh(now)) rep.add(r);
        }
        Collections.sort(rep, new Comparator<Report>() {
            @Override
            public int compare(Report a, Report b) {
                return Double.compare(Util.dist(baseLat, baseLon, a.lat, a.lon),
                        Util.dist(baseLat, baseLon, b.lat, b.lon));
            }
        });
        if (!rep.isEmpty()) {
            list.addView(heading("TRAPWATCH ALPR REPORTS NEARBY"));
            int shown = 0;
            for (Report r : rep) {
                if (shown++ >= 10) break;
                list.addView(reportRow(r));
            }
        }

        list.addView(heading("FLOCKLOCATIONS.COM \u00b7 WITHIN 10 KM"));
        if (!loaded) {
            list.addView(note(loading ? "Loading camera locations\u2026"
                    : failed ? "No camera data loaded yet." : "Tap REFRESH to load."));
            return;
        }
        ArrayList<Cam> sorted = new ArrayList<Cam>(cams);
        Collections.sort(sorted, new Comparator<Cam>() {
            @Override
            public int compare(Cam a, Cam b) {
                return Double.compare(Util.dist(baseLat, baseLon, a.lat, a.lon),
                        Util.dist(baseLat, baseLon, b.lat, b.lon));
            }
        });
        if (sorted.isEmpty()) {
            list.addView(note("No Flock cameras listed within 10 km of this point. "
                    + "Coverage is not complete."));
        } else {
            int limit = Math.min(sorted.size(), MAX_ROWS);
            for (int i = 0; i < limit; i++) {
                list.addView(camRow(sorted.get(i)));
            }
            if (sorted.size() > limit) {
                list.addView(note("Showing the " + limit + " nearest of " + sorted.size()
                        + " cameras."));
            }
        }
        updateStatus();
    }

    private void updateStatus() {
        if (loading) return;
        if (failed) {
            status.setText("Could not load cameras. Check internet, then tap REFRESH.");
            return;
        }
        if (!loaded) {
            status.setText("Open this tab to load cameras near you.");
            return;
        }
        String count = cams.size() + (truncated ? "+" : "");
        String s = count + " cameras within 10 km \u00b7 \u00a9 FlockLocations.com (CC BY 4.0)";
        if (act.st.demo) s += " \u00b7 DEMO LOCATION";
        status.setText(s);
    }

    private TextView heading(String text) {
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTextColor(C.CYAN);
        t.setTextSize(10);
        t.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        t.setLetterSpacing(0.14f);
        t.setPadding(0, dpx(10), 0, dpx(6));
        return t;
    }

    private TextView note(String text) {
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTextColor(C.DIM);
        t.setTextSize(11);
        t.setPadding(0, dpx(4), 0, dpx(10));
        return t;
    }

    private View baseRow() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpx(10), dpx(9), dpx(10), dpx(9));
        row.setBackground(Util.round(C.PANEL, 0, dpx(10)));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MP, WC);
        rp.bottomMargin = dpx(6);
        row.setLayoutParams(rp);
        return row;
    }

    private View dot(int color) {
        View dot = new View(getContext());
        dot.setBackground(Util.round(color, 0, dpx(5)));
        return dot;
    }

    private TextView mapButton(final double lat, final double lon, final String label) {
        TextView btn = new TextView(getContext());
        btn.setText("MAP");
        btn.setGravity(Gravity.CENTER);
        btn.setTextSize(10);
        btn.setTextColor(C.CYAN);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setLetterSpacing(0.08f);
        btn.setPadding(dpx(11), dpx(7), dpx(11), dpx(7));
        btn.setBackground(Util.round(C.PANEL2, C.LINE, dpx(8)));
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                act.openOnMap(lat, lon, label);
            }
        });
        return btn;
    }

    private View camRow(final Cam c) {
        LinearLayout row = (LinearLayout) baseRow();

        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dpx(10), dpx(10));
        dlp.rightMargin = dpx(10);
        row.addView(dot(C.VIOLET), dlp);

        LinearLayout col = new LinearLayout(getContext());
        col.setOrientation(VERTICAL);

        TextView t1 = new TextView(getContext());
        t1.setText(c.confirmed ? "Flock camera \u00b7 confirmed" : "Flock camera");
        t1.setTextColor(C.TEXT);
        t1.setTextSize(12);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(t1);

        TextView t2 = new TextView(getContext());
        double dm = Util.dist(act.st.lat, act.st.lon, c.lat, c.lon);
        String sub = Util.distText(dm) + " \u00b7 "
                + String.format(Locale.US, "%.4f, %.4f", c.lat, c.lon);
        if (c.since.length() > 0) sub += " \u00b7 listed " + c.since;
        t2.setText(sub);
        t2.setTextColor(C.DIM);
        t2.setTextSize(10);
        col.addView(t2);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.rightMargin = dpx(8);
        row.addView(col, clp);
        row.addView(mapButton(c.lat, c.lon, "Flock camera"), new LinearLayout.LayoutParams(WC, WC));
        return row;
    }

    private View reportRow(final Report r) {
        LinearLayout row = (LinearLayout) baseRow();

        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dpx(10), dpx(10));
        dlp.rightMargin = dpx(10);
        row.addView(dot(r.color()), dlp);

        LinearLayout col = new LinearLayout(getContext());
        col.setOrientation(VERTICAL);

        TextView t1 = new TextView(getContext());
        t1.setText("ALPR camera \u00b7 TrapWatch report");
        t1.setTextColor(C.TEXT);
        t1.setTextSize(12);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(t1);

        TextView t2 = new TextView(getContext());
        String sub = Util.distText(Util.dist(act.st.lat, act.st.lon, r.lat, r.lon))
                + " \u00b7 " + Util.ago(r.ts);
        if (r.author != null && r.author.length() > 0) sub += " \u00b7 by " + r.author;
        if (r.note != null && r.note.length() > 0) sub += " \u00b7 " + r.note;
        t2.setText(sub);
        t2.setTextColor(C.DIM);
        t2.setTextSize(10);
        col.addView(t2);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WC, 1f);
        clp.rightMargin = dpx(8);
        row.addView(col, clp);
        row.addView(mapButton(r.lat, r.lon, r.name()), new LinearLayout.LayoutParams(WC, WC));
        return row;
    }

    private static String get(String spec) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(spec).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "TrapWatch/1.6 (Android app; Flock camera viewer)");
            if (conn.getResponseCode() != 200) throw new Exception("HTTP " + conn.getResponseCode());
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
