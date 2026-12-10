package com.trapwatch;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Road routes from the OpenStreetMap OSRM demo server.
 * Gives a real driving line, distance and time, plus one alternative.
 */
public final class Router {

    public static class Route {
        public double[] lat = new double[0];
        public double[] lon = new double[0];
        public double metres;
        public double seconds;
    }

    public interface Callback {
        void onRoute(Route main, Route alt);

        void onFail();
    }

    private static final String BASE = "https://router.project-osrm.org/route/v1/driving/";
    private static final ExecutorService pool = Executors.newSingleThreadExecutor();
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final Map<String, Route[]> cache =
            Collections.synchronizedMap(new LinkedHashMap<String, Route[]>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Route[]> e) {
                    return size() > 12;
                }
            });
    private static long lastCall = 0L;

    private Router() {
    }

    public static void route(double aLat, double aLon, double bLat, double bLon, Callback cb) {
        fetch(BASE + fmt(aLon, aLat) + ";" + fmt(bLon, bLat)
                + "?overview=full&geometries=polyline&alternatives=2", cb);
    }

    /** Route through a via point, used for a detour around an alert. */
    public static void detour(double aLat, double aLon, double vLat, double vLon,
                              double bLat, double bLon, Callback cb) {
        fetch(BASE + fmt(aLon, aLat) + ";" + fmt(vLon, vLat) + ";" + fmt(bLon, bLat)
                + "?overview=full&geometries=polyline&alternatives=false", cb);
    }

    private static String fmt(double lon, double lat) {
        return String.format(java.util.Locale.US, "%.6f,%.6f", lon, lat);
    }

    private static void fetch(final String url, final Callback cb) {
        final Route[] cached = cache.get(url);
        if (cached != null) {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    cb.onRoute(cached[0], cached[1]);
                }
            });
            return;
        }
        pool.execute(new Runnable() {
            @Override
            public void run() {
                Route[] got = null;
                try {
                    long wait = 1100 - (System.currentTimeMillis() - lastCall);
                    if (wait > 0) Thread.sleep(wait);
                    got = parse(get(url));
                    if (got == null || got[0] == null) {
                        fail(cb);
                        return;
                    }
                    cache.put(url, got);
                } catch (Exception e) {
                    fail(cb);
                    return;
                }
                final Route[] res = got;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onRoute(res[0], res[1]);
                    }
                });
            }
        });
    }

    private static void fail(final Callback cb) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                cb.onFail();
            }
        });
    }

    private static String get(String spec) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(spec).openConnection();
        conn.setConnectTimeout(9000);
        conn.setReadTimeout(9000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "TrapWatch/1.0 (Android app)");
        try {
            if (conn.getResponseCode() != 200) throw new Exception("HTTP " + conn.getResponseCode());
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            lastCall = System.currentTimeMillis();
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    private static Route[] parse(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        if (!"Ok".equals(o.optString("code", "Ok"))) return null;
        JSONArray arr = o.getJSONArray("routes");
        Route[] out = new Route[2];
        for (int i = 0; i < Math.min(2, arr.length()); i++) {
            JSONObject r = arr.getJSONObject(i);
            Route rt = new Route();
            rt.metres = r.optDouble("distance", 0);
            rt.seconds = r.optDouble("duration", 0);
            double[][] pts = decode(r.getString("geometry"));
            rt.lat = pts[0];
            rt.lon = pts[1];
            out[i] = rt;
        }
        return out;
    }

    /** Google polyline format, precision 5. */
    private static double[][] decode(String s) {
        ArrayList<Double> lats = new ArrayList<>();
        ArrayList<Double> lons = new ArrayList<>();
        int index = 0, lat = 0, lon = 0;
        while (index < s.length()) {
            int b, shift = 0, result = 0;
            do {
                b = s.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            lat += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);

            shift = 0;
            result = 0;
            do {
                b = s.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            lon += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);

            lats.add(lat / 1e5);
            lons.add(lon / 1e5);
        }
        double[] la = new double[lats.size()];
        double[] lo = new double[lons.size()];
        for (int i = 0; i < la.length; i++) {
            la[i] = lats.get(i);
            lo[i] = lons.get(i);
        }
        return new double[][]{la, lo};
    }
}
