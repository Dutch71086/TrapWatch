package com.trapwatch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** OpenStreetMap tile map with report markers. */
public class MapScreen extends View {

    private static final int TILE = 256;

    private final State st;
    private final Store store;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Set<String> loading = Collections.synchronizedSet(new HashSet<String>());
    private final LinkedHashMap<String, Bitmap> cache =
            new LinkedHashMap<String, Bitmap>(48, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
                    return size() > 60;
                }
            };
    private final ScaleGestureDetector pinch;
    private Report sel;
    private float selSx = Float.NaN, selSy;

    private int zoom = 16;
    private boolean follow = true;
    private double centerLat = 34.0522;
    private double centerLon = -118.2437;
    private float downX, downY;
    private double dragLat, dragLon;
    private long downTime;
    private float pinchAccum = 1f;

    /** Reports that arrived live: id -> time until the pop animation ends. */
    private final HashMap<String, Long> popUntil = new HashMap<String, Long>();
    private final Set<String> known = new HashSet<String>();
    private boolean primed;

    private boolean hasDest;
    private double destLat, destLon;
    private String destLabel = "Destination";
    private Router.Route route, altRoute;
    private boolean routing;
    private String routeErr = "";
    private double routeFromLat, routeFromLon;
    private long nextRouteAt;

    public MapScreen(Context c, State st, Store store) {
        super(c);
        this.st = st;
        this.store = store;
        setBackgroundColor(0xFF0A0F16);
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector det) {
                pinchAccum *= det.getScaleFactor();
                if (pinchAccum > 1.7f) {
                    if (zoom < 18) zoom++;
                    pinchAccum = 1f;
                    invalidate();
                } else if (pinchAccum < 0.6f) {
                    if (zoom > 11) zoom--;
                    pinchAccum = 1f;
                    invalidate();
                }
                return true;
            }
        });
    }

    /** Look for reports that arrived since the last check and start their pop. */
    private void detectNew() {
        long now = System.currentTimeMillis();
        if (!primed) {
            for (Report r : store.reports) known.add(r.id);
            primed = true;
            return;
        }
        int n = 0;
        Report best = null;
        double bestD = Double.MAX_VALUE;
        for (Report r : store.reports) {
            if (!r.fresh(now)) continue;
            if (!known.add(r.id)) continue;
            n++;
            popUntil.put(r.id, now + 6000);
            double dd = Util.dist(st.lat, st.lon, r.lat, r.lon);
            if (dd < bestD) {
                bestD = dd;
                best = r;
            }
        }
        if (n == 0) return;
        final String msg = n == 1 && best != null
                ? "LIVE \u00b7 " + best.name() + " \u00b7 " + Util.distText(bestD)
                : "LIVE \u00b7 " + n + " NEW REPORTS";
        ui.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(getContext(), msg, Toast.LENGTH_LONG).show();
            }
        });
    }

    public void refresh() {
        if (sel != null) {
            long t = System.currentTimeMillis();
            Report match = null;
            for (Report r : store.reports) {
                if (r.id.equals(sel.id)) {
                    match = r;
                    break;
                }
            }
            sel = match != null && match.fresh(t) ? match : null;
        }
        detectNew();
        if (follow && st.hasFix) {
            centerLat = st.lat;
            centerLon = st.lon;
        }
        if (hasDest && st.hasFix && !routing && System.currentTimeMillis() > nextRouteAt
                && (route == null || Util.dist(st.lat, st.lon, routeFromLat, routeFromLon) > 250)) {
            routeNow();
        }
        invalidate();
    }

    public boolean hasRoute() {
        return route != null;
    }

    /** The report the user tapped, or null. */
    public Report selected() {
        return sel;
    }

    public void select(Report r) {
        sel = r;
        invalidate();
    }

    public void clearSelection() {
        sel = null;
        invalidate();
    }

    public double routeMetres() {
        return route == null ? 0 : route.metres;
    }

    public double routeMinutes() {
        return route == null ? 0 : route.seconds / 60.0;
    }

    public boolean isRouting() {
        return routing;
    }

    public String routeError() {
        return routeErr.length() == 0 ? null : routeErr;
    }

    private void routeNow() {
        if (!hasDest || !st.hasFix) return;
        final double aLat = st.lat, aLon = st.lon;
        final double bLat = destLat, bLon = destLon;
        routing = true;
        routeErr = "";
        nextRouteAt = System.currentTimeMillis() + 20000;
        Router.route(aLat, aLon, bLat, bLon, new Router.Callback() {
            @Override
            public void onRoute(Router.Route main, Router.Route alt) {
                if (!hasDest || destLat != bLat || destLon != bLon) return;
                route = main;
                altRoute = alt;
                routing = false;
                routeFromLat = aLat;
                routeFromLon = aLon;
                invalidate();
            }

            @Override
            public void onFail() {
                routing = false;
                routeErr = "No road route. Check internet.";
                nextRouteAt = System.currentTimeMillis() + 30000;
                invalidate();
            }
        });
    }

    /** True when the point is within 150 m of the drawn route. */
    private boolean nearRoute(double lat, double lon) {
        return distToRoute(lat, lon) < 150;
    }

    private double distToRoute(double lat, double lon) {
        if (route == null || route.lat.length < 2) return Double.MAX_VALUE;
        double kx = 111320.0 * Math.cos(Math.toRadians(lat));
        double ky = 111320.0;
        double best = Double.MAX_VALUE;
        for (int i = 1; i < route.lat.length; i++) {
            double ax = (route.lon[i - 1] - lon) * kx;
            double ay = (route.lat[i - 1] - lat) * ky;
            double bx = (route.lon[i] - lon) * kx;
            double by = (route.lat[i] - lat) * ky;
            double dx = bx - ax, dy = by - ay;
            double len = dx * dx + dy * dy;
            double t = len == 0 ? 0 : -(ax * dx + ay * dy) / len;
            t = Math.max(0, Math.min(1, t));
            double px = ax + t * dx, py = ay + t * dy;
            double dd = Math.hypot(px, py);
            if (dd < best) best = dd;
        }
        return best;
    }

    /** Live reports that sit on the route. */
    public int alertsOnRoute() {
        if (route == null) return 0;
        long now = System.currentTimeMillis();
        int n = 0;
        for (Report r : store.reports) {
            if (r.fresh(now) && nearRoute(r.lat, r.lon)) n++;
        }
        return n;
    }

    /** Nearest live report on the route, or null. */
    public Report routeAlert() {
        if (route == null) return null;
        long now = System.currentTimeMillis();
        Report best = null;
        double bestD = Double.MAX_VALUE;
        for (Report r : store.reports) {
            if (!r.fresh(now) || !nearRoute(r.lat, r.lon)) continue;
            double d = Util.dist(st.lat, st.lon, r.lat, r.lon);
            if (d < bestD) {
                bestD = d;
                best = r;
            }
        }
        return best;
    }

    /** Route around the alert that sits on the current route. */
    public void detour() {
        final Report a = routeAlert();
        if (a == null) {
            Toast.makeText(getContext(), "No alert on the route to avoid", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!st.hasFix || routing) return;
        routing = true;
        routeErr = "";
        invalidate();
        double brg = Util.bearing(a.lat, a.lon, st.lat, st.lon);
        double vLat = a.lat + 500 * Math.cos(Math.toRadians(brg)) / 111320.0;
        double vLon = a.lon + 500 * Math.sin(Math.toRadians(brg))
                / (111320.0 * Math.cos(Math.toRadians(a.lat)));
        final double bLat = destLat, bLon = destLon;
        Router.detour(st.lat, st.lon, vLat, vLon, bLat, bLon, new Router.Callback() {
            @Override
            public void onRoute(Router.Route main, Router.Route alt) {
                routing = false;
                if (!hasDest || destLat != bLat || destLon != bLon) return;
                route = main;
                altRoute = null;
                routeFromLat = st.lat;
                routeFromLon = st.lon;
                invalidate();
                Toast.makeText(getContext(), "Detour set around " + a.name(), Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onFail() {
                routing = false;
                routeErr = "No detour found.";
                invalidate();
                Toast.makeText(getContext(), "No detour found", Toast.LENGTH_SHORT).show();
            }
        });
    }

    public void zoomIn() {
        zoom = Math.min(18, zoom + 1);
        invalidate();
    }

    public void zoomOut() {
        zoom = Math.max(11, zoom - 1);
        invalidate();
    }

    public void recenter() {
        follow = true;
        centerLat = st.lat;
        centerLon = st.lon;
        invalidate();
    }

    public boolean hasDest() {
        return hasDest;
    }

    public String destLabel() {
        return destLabel;
    }

    public double destLat() {
        return destLat;
    }

    public double destLon() {
        return destLon;
    }

    public double destMetres() {
        return Util.dist(st.lat, st.lon, destLat, destLon);
    }

    /** Set the destination, then fit the map so both points show. */
    public void setDestination(double lat, double lon, String label) {
        hasDest = true;
        destLat = lat;
        destLon = lon;
        destLabel = label == null || label.length() == 0 ? "Destination" : label;
        follow = false;
        centerLat = (st.lat + lat) / 2.0;
        centerLon = (st.lon + lon) / 2.0;
        fitBoth();
        route = null;
        altRoute = null;
        routeErr = "";
        routeNow();
        invalidate();
    }

    public void renameDestination(String label) {
        if (!hasDest || label == null || label.length() == 0) return;
        destLabel = label;
        invalidate();
    }

    public void clearDestination() {
        hasDest = false;
        route = null;
        altRoute = null;
        routing = false;
        routeErr = "";
        invalidate();
    }

    private void fitBoth() {
        if (!st.hasFix) return;
        int w = Math.max(getWidth(), 720);
        int h = Math.max(getHeight(), 900);
        for (int z = 17; z >= 5; z--) {
            zoom = z;
            double[] a = worldPx(st.lat, st.lon);
            double[] b = worldPx(destLat, destLon);
            double span = Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1]));
            if (span < Math.min(w, h) * 0.55) return;
        }
    }

    private double[] worldPx(double lat, double lon) {
        double n = 1 << zoom;
        double x = (lon + 180.0) / 360.0 * n * TILE;
        double rad = Math.toRadians(Math.max(-85.0, Math.min(85.0, lat)));
        double y = (1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2 * n * TILE;
        return new double[]{x, y};
    }

    private double[] latLonFromPx(double x, double y) {
        double n = 1 << zoom;
        double lon = x / (n * TILE) * 360.0 - 180.0;
        double ty = y / (n * TILE);
        double lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * ty))));
        return new double[]{lat, lon};
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        double[] c = worldPx(centerLat, centerLon);
        double ox = c[0] - w / 2.0;
        double oy = c[1] - h / 2.0;
        int tiles = 1 << zoom;
        int tx0 = (int) Math.floor(ox / TILE);
        int ty0 = (int) Math.floor(oy / TILE);
        int tx1 = (int) Math.floor((ox + w) / TILE);
        int ty1 = (int) Math.floor((oy + h) / TILE);

        for (int ty = ty0; ty <= ty1; ty++) {
            if (ty < 0 || ty >= tiles) continue;
            for (int tx = tx0; tx <= tx1; tx++) {
                int wx = ((tx % tiles) + tiles) % tiles;
                String key = zoom + "/" + wx + "/" + ty;
                Bitmap b;
                synchronized (cache) {
                    b = cache.get(key);
                }
                float sx = (float) (tx * (double) TILE - ox);
                float sy = (float) (ty * (double) TILE - oy);
                if (b != null && !b.isRecycled()) {
                    cv.drawBitmap(b, sx, sy, tp);
                } else {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(C.PANEL);
                    cv.drawRect(sx, sy, sx + TILE, sy + TILE, p);
                    request(key);
                }
            }
        }

        float d = Util.dp(getContext(), 1f);
        long now = System.currentTimeMillis();

        // --- road route ---
        if (route != null && route.lat.length > 1) {
            Path path = new Path();
            for (int i = 0; i < route.lat.length; i++) {
                double[] wp = worldPx(route.lat[i], route.lon[i]);
                float x = (float) (wp[0] - ox);
                float y = (float) (wp[1] - oy);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setPathEffect(null);
            p.setStrokeWidth(9 * d);
            p.setColor(0xAA0B1119);
            cv.drawPath(path, p);
            p.setStrokeWidth(5 * d);
            p.setColor(0xFF35A0FF);
            cv.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }

        // --- straight line while no route is loaded ---
        if (hasDest && route == null) {
            double[] a = worldPx(st.lat, st.lon);
            double[] b = worldPx(destLat, destLon);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xAA00E5FF);
            p.setPathEffect(new DashPathEffect(new float[]{10 * d, 8 * d}, 0));
            cv.drawLine((float) (a[0] - ox), (float) (a[1] - oy),
                    (float) (b[0] - ox), (float) (b[1] - oy), p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
        }

        // --- report markers, with live distance labels ---
        int live = 0;
        ArrayList<Report> fresh = new ArrayList<Report>();
        ArrayList<Report> popped = new ArrayList<Report>();
        ArrayList<String> done = new ArrayList<String>();
        for (Report r : store.reports) {
            if (!r.fresh(now)) continue;
            live++;
            fresh.add(r);
            Long until = popUntil.get(r.id);
            if (until != null) {
                if (now < until) popped.add(r);
                else done.add(r.id);
            }
        }
        for (String id : done) popUntil.remove(id);
        selSx = Float.NaN;
        Report selRep = null;
        for (Report r : fresh) {
            if (sel != null && sel.id.equals(r.id)) selRep = r;
        }
        if (selRep != null) {
            double[] sp = worldPx(selRep.lat, selRep.lon);
            selSx = (float) (sp[0] - ox);
            selSy = (float) (sp[1] - oy);
        }
        for (Report r : fresh) {
            if (r == selRep || popped.contains(r)) continue;
            drawMarker(cv, r, ox, oy, w, h, d, now, false);
        }
        for (Report r : popped) {
            if (r == selRep) continue;
            drawMarker(cv, r, ox, oy, w, h, d, now, true);
        }
        if (selRep != null) {
            drawMarker(cv, selRep, ox, oy, w, h, d, now, popped.contains(selRep));
        }
        if (!popped.isEmpty()) postInvalidateDelayed(33);

        // --- own position ---
        if (st.hasFix) {
            double[] wp = worldPx(st.lat, st.lon);
            float x = (float) (wp[0] - ox);
            float y = (float) (wp[1] - oy);
            p.setColor(C.CYAN);
            p.setAlpha(60);
            cv.drawCircle(x, y, 18 * d, p);
            p.setAlpha(255);
            p.setColor(C.CYAN);
            cv.drawCircle(x, y, 7 * d, p);
            p.setColor(C.BG);
            cv.drawCircle(x, y, 3 * d, p);
        }

        // --- destination pin ---
        if (hasDest) {
            double[] b = worldPx(destLat, destLon);
            float bx = (float) (b[0] - ox);
            float by = (float) (b[1] - oy);
            p.setColor(C.AMBER);
            p.setAlpha(70);
            cv.drawCircle(bx, by, 16 * d, p);
            p.setAlpha(255);
            p.setColor(C.AMBER);
            cv.drawCircle(bx, by, 7 * d, p);
            p.setColor(C.BG);
            cv.drawCircle(bx, by, 3 * d, p);
            label(cv, bx, by, "DEST \u00b7 " + Util.distText(destMetres()), C.AMBER, d);
        }

        // --- live badge ---
        long pulse = (SystemClock.uptimeMillis() / 700) % 2;
        p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        p.setTextSize(9.5f * d);
        p.setTextAlign(Paint.Align.LEFT);
        String badge = "LIVE \u00b7 " + live + (live == 1 ? " REPORT" : " REPORTS");
        String sat = !st.hasFix ? "NO GPS FIX"
                : st.demo ? "DEMO \u00b7 NO SATELLITES"
                : (st.sats > 0
                ? st.sats + " SAT \u00b7 \u00b1" + Math.round(st.accuracy) + " m"
                : "GPS \u00b7 \u00b1" + Math.round(st.accuracy) + " m");
        float bw = Math.max(p.measureText(badge), p.measureText(sat));
        p.setColor(0xCC0B1119);
        cv.drawRoundRect(12 * d, 62 * d, 12 * d + bw + 30 * d, 100 * d, 11 * d, 11 * d, p);
        p.setColor(pulse == 0 ? C.GREEN : 0x5538F57A);
        cv.drawCircle(23 * d, 73 * d, 3.5f * d, p);
        p.setColor(C.GREEN);
        cv.drawText(badge, 32 * d, 76.5f * d, p);
        p.setTextSize(8.5f * d);
        p.setColor(st.demo || !st.hasFix ? C.AMBER : C.DIM);
        cv.drawText(sat, 32 * d, 92 * d, p);

        // --- attribution and scale ---
        p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(9 * d);
        p.setColor(C.DIM);
        String scale = zoom <= 12 ? "2 km" : zoom <= 13 ? "1 km" : zoom <= 14 ? "500 m"
                : zoom <= 15 ? "250 m" : zoom <= 16 ? "100 m" : zoom <= 17 ? "50 m" : "25 m";
        cv.drawText(scale, 12 * d, h - 12 * d, p);
        p.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("© OpenStreetMap", w - 12 * d, h - 12 * d, p);
        p.setTextAlign(Paint.Align.LEFT);

        if (follow) {
            p.setColor(C.CYAN);
            cv.drawCircle(w - 18 * d, 18 * d, 3 * d, p);
        }
    }

    /** One report marker. A fresh arrival pops: ring pulse plus a quick scale up. */
    private void drawMarker(Canvas cv, Report r, double ox, double oy, float w, float h,
                            float d, long now, boolean hot) {
        double[] wp = worldPx(r.lat, r.lon);
        float x = (float) (wp[0] - ox);
        float y = (float) (wp[1] - oy);
        if (x < -40 * d || y < -40 * d || x > w + 40 * d || y > h + 40 * d) return;
        int col = r.color();
        float scale = 1f;
        if (hot) {
            long until = popUntil.get(r.id);
            float t = Math.max(0f, Math.min(1f, 1f - (until - now) / 6000f));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f * d);
            p.setColor(col);
            p.setAlpha((int) (200 * (1f - t)));
            cv.drawCircle(x, y, (14f + 30f * t) * d, p);
            p.setStyle(Paint.Style.FILL);
            p.setAlpha(255);
            scale = 1f + 0.8f * Math.max(0f, 1f - t * 3f);
        }
        p.setColor(col);
        p.setAlpha(60);
        cv.drawCircle(x, y, 15 * d * scale, p);
        p.setAlpha(255);
        p.setColor(col);
        cv.drawCircle(x, y, 8 * d * scale, p);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(8.5f * d * scale);
        p.setColor(C.BG);
        cv.drawText(glyph(r.type), x, y + 3f * d * scale, p);
        p.setTextAlign(Paint.Align.LEFT);
        if (sel != null && sel.id.equals(r.id)) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f * d);
            p.setColor(0xFFFFFFFF);
            p.setAlpha(220);
            cv.drawCircle(x, y, 14 * d, p);
            p.setStyle(Paint.Style.FILL);
            p.setAlpha(255);
        }
        boolean covered = !Float.isNaN(selSx) && (sel == null || !sel.id.equals(r.id))
                && Math.hypot(x - selSx, y - selSy) < 40 * d;
        if ((zoom >= 14 || hot) && !covered) {
            String t = (hot ? "NEW \u00b7 " : "") + r.name() + " \u00b7 "
                    + Util.distText(Util.dist(st.lat, st.lon, r.lat, r.lon));
            label(cv, x, y, t, col, d);
        }
    }

    /** One letter for the report type, for the dot centre. */
    private String glyph(int type) {
        String s = "SRAUCF";
        int i = Math.max(0, Math.min(s.length() - 1, type));
        return s.substring(i, i + 1);
    }

    private void label(Canvas cv, float x, float y, String text, int color, float d) {
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(9.5f * d);
        p.setTextAlign(Paint.Align.LEFT);
        float pad = 4 * d;
        float tw = p.measureText(text);
        float lx = x + 12 * d;
        if (lx + tw + pad * 2 > cv.getWidth() - 4 * d) lx = x - 12 * d - tw - pad * 2;
        float ly = y - 8 * d;
        p.setColor(0xCC0B1119);
        cv.drawRoundRect(lx, ly, lx + tw + pad * 2, ly + 14 * d, 4 * d, 4 * d, p);
        p.setColor(color);
        cv.drawText(text, lx + pad, ly + 10.5f * d, p);
    }

    private void request(final String key) {
        if (!loading.add(key)) return;
        pool.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                HttpURLConnection conn = null;
                try {
                    URL url = new URL("https://tile.openstreetmap.org/" + key + ".png");
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setInstanceFollowRedirects(true);
                    conn.setRequestProperty("User-Agent", "TrapWatch/1.0 (Android app)");
                    if (conn.getResponseCode() == 200) {
                        InputStream in = conn.getInputStream();
                        b = BitmapFactory.decodeStream(in);
                        in.close();
                    }
                } catch (Exception ignored) {
                } finally {
                    if (conn != null) conn.disconnect();
                }
                final Bitmap got = b;
                loading.remove(key);
                if (got != null) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            synchronized (cache) {
                                cache.put(key, got);
                            }
                            invalidate();
                        }
                    });
                }
            }
        });
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                dragLat = centerLat;
                dragLon = centerLon;
                downTime = SystemClock.uptimeMillis();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() == 1) {
                    double[] start = worldPx(dragLat, dragLon);
                    double[] ll = latLonFromPx(start[0] - (e.getX() - downX),
                            start[1] - (e.getY() - downY));
                    centerLat = ll[0];
                    centerLon = ll[1];
                    follow = false;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                long held = SystemClock.uptimeMillis() - downTime;
                boolean still = Math.abs(e.getX() - downX) < Util.dp(getContext(), 10)
                        && Math.abs(e.getY() - downY) < Util.dp(getContext(), 10);
                if (still && held < 250) {
                    tap(e.getX(), e.getY());
                } else if (still && held >= 500) {
                    dropDest(e.getX(), e.getY());
                }
                return true;
            default:
                return true;
        }
    }

    /** Long press on the map sets a destination at that point. */
    private void dropDest(float x, float y) {
        double[] c = worldPx(centerLat, centerLon);
        final double[] ll = latLonFromPx(c[0] - getWidth() / 2.0 + x,
                c[1] - getHeight() / 2.0 + y);
        setDestination(ll[0], ll[1], "Dropped pin");
        Toast.makeText(getContext(), "Destination set at the pin", Toast.LENGTH_SHORT).show();
        Geo.reverse(ll[0], ll[1], new Geo.Callback() {
            @Override
            public void onPlace(double lat, double lon, String name) {
                renameDestination(name);
            }

            @Override
            public void onFail() {
            }
        });
    }

    private void tap(float x, float y) {
        float w = getWidth();
        float h = getHeight();
        double[] c = worldPx(centerLat, centerLon);
        double ox = c[0] - w / 2.0;
        double oy = c[1] - h / 2.0;
        float best = Util.dp(getContext(), 30);
        Report hit = null;
        long now = System.currentTimeMillis();
        for (Report r : store.reports) {
            if (!r.fresh(now)) continue;
            double[] wp = worldPx(r.lat, r.lon);
            float dx = (float) (wp[0] - ox) - x;
            float dy = (float) (wp[1] - oy) - y;
            float dd = (float) Math.hypot(dx, dy);
            if (dd < best) {
                best = dd;
                hit = r;
            }
        }
        if (hit == null) {
            if (sel != null) {
                sel = null;
                invalidate();
            }
            return;
        }
        sel = hit;
        invalidate();
    }
}
