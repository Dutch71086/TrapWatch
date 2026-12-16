package com.trapwatch;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Locale;

/** Report storage on the device, as a small JSON file. */
public class Store {

    private static Store instance;

    public final ArrayList<Report> reports = new ArrayList<>();
    private final Context ctx;
    private long seenStamp = 0L;
    /** Bumped when the list changes, so the UI can redraw. */
    public long version = 0L;

    private Store(Context c) {
        ctx = c.getApplicationContext();
        load();
    }

    public static synchronized Store get(Context c) {
        if (instance == null) instance = new Store(c);
        return instance;
    }

    private File file() {
        return new File(ctx.getFilesDir(), "reports.json");
    }

    public void load() {
        reports.clear();
        File f = file();
        if (!f.exists()) {
            seed();
            save();
            return;
        }
        try {
            String s = read(f);
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Report r = new Report();
                r.id = o.optString("id", "r" + i);
                r.type = o.optInt("type", Report.SPEED_TRAP);
                r.lat = o.optDouble("lat", 0);
                r.lon = o.optDouble("lon", 0);
                r.ts = o.optLong("ts", 0);
                r.note = o.optString("note", "");
                r.author = o.optString("author", "");
                // Reports filed on a phone start with "u". Older saved files have no
                // synced flag, so treat them as pending upload.
                r.synced = o.optBoolean("synced", !r.id.startsWith("u"));
                reports.add(r);
            }
        } catch (Exception e) {
            reports.clear();
            seed();
        }
        prune();
        seenStamp = f.lastModified();
    }

    public void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Report r : reports) {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("type", r.type);
                o.put("lat", r.lat);
                o.put("lon", r.lon);
                o.put("ts", r.ts);
                o.put("note", r.note);
                o.put("author", r.author == null ? "" : r.author);
                o.put("synced", r.synced);
                arr.put(o);
            }
            FileOutputStream out = new FileOutputStream(file());
            out.write(arr.toString().getBytes("UTF-8"));
            out.close();
            seenStamp = file().lastModified();
        } catch (Exception ignored) {
        }
    }

    public void add(Report r) {
        reports.add(0, r);
        prune();
        save();
        version++;
    }

    /** Add fresh reports from other phones. Returns true when the list changed. */
    public boolean mergeRemote(ArrayList<Report> remote) {
        if (remote == null || remote.isEmpty()) return false;
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Report r : remote) {
            if (r == null || r.id == null || r.id.length() == 0) continue;
            if (!r.fresh(now)) continue;
            boolean exists = false;
            for (Report cur : reports) {
                if (cur.id.equals(r.id)) {
                    exists = true;
                    break;
                }
            }
            if (exists) continue;
            r.synced = true;
            reports.add(0, r);
            changed = true;
        }
        if (changed) {
            prune();
            save();
            version++;
        }
        return changed;
    }

    /** Reload the list when the file changed on disk, e.g. from a sync. */
    public boolean reloadIfChanged() {
        long m = file().lastModified();
        if (m == 0L) return false;
        if (seenStamp == 0L) {
            seenStamp = m;
            return false;
        }
        if (m == seenStamp) return false;
        seenStamp = m;
        load();
        return true;
    }

    /** Reports that are still live, for the scan readout. */
    public int freshCount() {
        long now = System.currentTimeMillis();
        int n = 0;
        for (Report r : reports) {
            if (r.fresh(now)) n++;
        }
        return n;
    }

    private void prune() {
        long now = System.currentTimeMillis();
        for (Iterator<Report> it = reports.iterator(); it.hasNext(); ) {
            if (!it.next().fresh(now)) it.remove();
        }
    }

    /** Nearest fresh report, or null. */
    public Report nearest(double lat, double lon) {
        Report best = null;
        double bestD = Double.MAX_VALUE;
        long now = System.currentTimeMillis();
        for (Report r : reports) {
            if (!r.fresh(now)) continue;
            double d = Util.dist(lat, lon, r.lat, r.lon);
            if (d < bestD) {
                bestD = d;
                best = r;
            }
        }
        return best;
    }

    private static String read(File f) throws Exception {
        InputStream in = new FileInputStream(f);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    /** Demo reports around a city centre so the app has data on first run. */
    private void seed() {
        double lat = 34.0522, lon = -118.2437;
        long now = System.currentTimeMillis();
        add(lat, lon, Report.POLICE_RADAR, 190, -60, 12, "Laser from the median");
        add(lat, lon, Report.SPEED_TRAP, 410, 330, 26, "Two units, side road");
        add(lat, lon, Report.ALPR, 240, 520, 3 * 24 * 60, "Flock-style camera, pole mount");
        add(lat, lon, Report.UNDERCOVER, -520, -430, 8, "Dark sedan, no markings");
        add(lat, lon, Report.CHECKPOINT, 1150, 120, 41, "Sobriety checkpoint");
        add(lat, lon, Report.ALPR, 780, -950, 10 * 24 * 60, "Camera on the overpass");
        add(lat, lon, Report.SPEED_TRAP, -1200, 820, 55, "Motorcycle unit");
    }

    private void add(double baseLat, double baseLon, int type, double north, double east,
                     long ageMin, String note) {
        Report r = new Report();
        r.id = String.format(Locale.US, "d%d%d", type, Math.round(north + east));
        r.type = type;
        r.lat = baseLat + north / 111320.0;
        r.lon = baseLon + east / (111320.0 * Math.cos(Math.toRadians(baseLat)));
        r.ts = System.currentTimeMillis() - ageMin * 60 * 1000;
        r.note = note;
        r.synced = true;
        reports.add(r);
    }
}
