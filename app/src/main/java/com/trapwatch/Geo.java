package com.trapwatch;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Place search and reverse lookup with the OpenStreetMap Nominatim service.
 * One request at a time, at most one per second, as the service asks.
 */
public final class Geo {

    public interface Callback {
        void onPlace(double lat, double lon, String name);

        void onFail();
    }

    private static final ExecutorService pool = Executors.newSingleThreadExecutor();
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static long lastCall = 0L;

    private Geo() {
    }

    /** Find one place by name, or by "lat,lon". */
    public static void search(final String q, final Callback cb) {
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String body = get("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q="
                            + URLEncoder.encode(q, "UTF-8"));
                    JSONArray arr = new JSONArray(body);
                    if (arr.length() == 0) {
                        fail(cb);
                        return;
                    }
                    JSONObject o = arr.getJSONObject(0);
                    final double lat = o.getDouble("lat");
                    final double lon = o.getDouble("lon");
                    final String name = shortName(o.optString("display_name", q));
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onPlace(lat, lon, name);
                        }
                    });
                } catch (Exception e) {
                    fail(cb);
                }
            }
        });
    }

    /** Name of the place at a point. */
    public static void reverse(final double lat, final double lon, final Callback cb) {
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String body = get("https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&lat="
                            + lat + "&lon=" + lon);
                    JSONObject o = new JSONObject(body);
                    String full = o.optString("display_name", "");
                    if (full.length() == 0) {
                        fail(cb);
                        return;
                    }
                    final String name = shortName(full);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onPlace(lat, lon, name);
                        }
                    });
                } catch (Exception e) {
                    fail(cb);
                }
            }
        });
    }

    /** "34.05,-118.24" to a point, or null. */
    public static double[] coords(String s) {
        String[] parts = s.split(",");
        if (parts.length != 2) return null;
        try {
            double lat = Double.parseDouble(parts[0].trim());
            double lon = Double.parseDouble(parts[1].trim());
            if (Math.abs(lat) > 90 || Math.abs(lon) > 180) return null;
            return new double[]{lat, lon};
        } catch (Exception e) {
            return null;
        }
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
        long wait = 1100 - (System.currentTimeMillis() - lastCall);
        if (wait > 0) Thread.sleep(wait);
        HttpURLConnection conn = (HttpURLConnection) new URL(spec).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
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

    /** Keep the first two parts of "Street 1, Suburb, City, Region, Country". */
    private static String shortName(String full) {
        String[] parts = full.split(", ");
        if (parts.length <= 1) return full;
        if (parts.length == 2) return parts[0] + ", " + parts[1];
        return parts[0] + ", " + parts[1];
    }
}
