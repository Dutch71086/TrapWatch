package com.trapwatch;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

public class MainActivity extends Activity implements LocationListener {

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    public final State st = new State();
    private Store store;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final TextView[] tabs = new TextView[6];
    private final View[] screens = new View[6];

    private FrameLayout content;
    private TextView status;
    private TextView scanBar;
    private RadarScreen radar;
    private MapScreen map;
    private FlockScreen flock;
    private ReportScreen reports;
    private RadioScreen radio;
    private EditText destInput;
    private LinearLayout destCard;
    private TextView destName;
    private TextView destInfo;
    private LinearLayout alertRow;
    private TextView routeAlert;
    private TextView detourBtn;
    private LinearLayout selCard;
    private TextView selName;
    private TextView selInfo;
    private TextView selNote;
    private ToneGenerator tone;
    private String lastAlertId = "";
    private long lastAlertAt = 0L;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (st.demo) st.speedMps = 13.4f;
            st.rfPercent = Rf.level(MainActivity.this);
            status.setText(st.hasFix
                    ? (st.demo ? "DEMO" : (st.sats > 0 ? "GPS \u00b7 " + st.sats + " SAT" : "GPS LIVE"))
                    : "NO GPS");
            status.setTextColor(st.hasFix ? (st.demo ? C.AMBER : C.GREEN) : C.DIM);
            if (store.reloadIfChanged()) {
                map.refresh();
                reports.refresh();
            }
            scanBar.setText("AUTO SCAN LIVE \u00b7 4 SOURCES \u00b7 " + store.freshCount() + " REPORTS"
                    + (st.hasFix ? " \u00b7 " + (st.demo ? "DEMO" : "GPS") : " \u00b7 NO GPS")
                    + " \u00b7 " + st.rfPercent + "% RF \u00b7 500 ms");
            radar.refresh();
            map.refresh();
            updateDest();
            updateSel();
            reports.refresh();
            checkAlert();
            ui.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = Store.get(this);
        buildUi();
        Sync.get(this, store).start(new Sync.Listener() {
            @Override
            public void onReportsChanged() {
                map.refresh();
                reports.refresh();
            }
        });
        show(0);
        askPermissions();
        startLocation();
        ui.post(tick);
    }

    private int dpx(float v) {
        return Math.round(Util.dp(this, v));
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C.BG);
        root.setFitsSystemWindows(true);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dpx(16), dpx(12), dpx(16), dpx(12));

        TextView title = new TextView(this);
        title.setText("TRAPWATCH");
        title.setTextColor(C.TEXT);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.22f);
        head.addView(title, new LinearLayout.LayoutParams(0, WC, 1f));

        status = new TextView(this);
        status.setText("STARTING");
        status.setTextColor(C.CYAN);
        status.setTextSize(10);
        status.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        status.setPadding(dpx(10), dpx(6), dpx(10), dpx(6));
        status.setBackground(Util.round(C.PANEL2, C.LINE, dpx(14)));
        head.addView(status, new LinearLayout.LayoutParams(WC, WC));
        root.addView(head, new LinearLayout.LayoutParams(MP, WC));

        View div = new View(this);
        div.setBackgroundColor(C.LINE);
        root.addView(div, new LinearLayout.LayoutParams(MP, Math.max(1, dpx(1))));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MP, 0, 1f));

        scanBar = new TextView(this);
        scanBar.setText("AUTO SCAN STARTING");
        scanBar.setTextColor(C.DIM);
        scanBar.setTextSize(9);
        scanBar.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        scanBar.setLetterSpacing(0.05f);
        scanBar.setPadding(dpx(16), dpx(5), dpx(16), dpx(5));
        root.addView(scanBar, new LinearLayout.LayoutParams(MP, WC));

        View div2 = new View(this);
        div2.setBackgroundColor(C.LINE);
        root.addView(div2, new LinearLayout.LayoutParams(MP, Math.max(1, dpx(1))));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(C.PANEL);
        String[] names = {"SCAN", "MAP", "FLOCK", "REPORT", "RADIO", "INFO"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(C.DIM);
            t.setTextSize(11);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setLetterSpacing(0.12f);
            t.setPadding(0, dpx(15), 0, dpx(15));
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    show(idx);
                }
            });
            nav.addView(t, new LinearLayout.LayoutParams(0, WC, 1f));
            tabs[i] = t;
        }
        root.addView(nav, new LinearLayout.LayoutParams(MP, WC));
        setContentView(root);

        radar = new RadarScreen(this, st, store);
        map = new MapScreen(this, st, store);
        flock = new FlockScreen(this);
        reports = new ReportScreen(this);
        radio = new RadioScreen(this);
        screens[0] = radar;
        screens[1] = mapWrapper();
        screens[2] = flock;
        screens[3] = reports;
        screens[4] = radio;
        screens[5] = new InfoScreen(this);
    }

    private View mapWrapper() {
        FrameLayout f = new FrameLayout(this);
        f.addView(map, new FrameLayout.LayoutParams(MP, MP));

        // destination search bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Util.round(C.PANEL2, C.LINE, dpx(12)));
        bar.setPadding(dpx(12), 0, dpx(6), 0);

        destInput = new EditText(this);
        destInput.setHint("Destination \u2014 place or lat,lon");
        destInput.setHintTextColor(C.DIM);
        destInput.setTextColor(C.TEXT);
        destInput.setTextSize(12);
        destInput.setSingleLine(true);
        destInput.setBackground(null);
        destInput.setPadding(0, dpx(10), dpx(8), dpx(10));
        destInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        destInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    searchDestination();
                    return true;
                }
                return false;
            }
        });
        bar.addView(destInput, new LinearLayout.LayoutParams(0, WC, 1f));

        TextView go = new TextView(this);
        go.setText("GO");
        go.setGravity(Gravity.CENTER);
        go.setTextSize(11);
        go.setTextColor(C.BG);
        go.setTypeface(Typeface.DEFAULT_BOLD);
        go.setLetterSpacing(0.1f);
        go.setPadding(dpx(14), dpx(10), dpx(14), dpx(10));
        go.setBackground(Util.round(C.CYAN, 0, dpx(9)));
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                searchDestination();
            }
        });
        bar.addView(go, new LinearLayout.LayoutParams(WC, WC));

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(MP, WC);
        barLp.setMargins(dpx(12), dpx(12), dpx(12), 0);
        f.addView(bar, barLp);

        // destination card, live distance and ETA
        destCard = new LinearLayout(this);
        destCard.setOrientation(LinearLayout.VERTICAL);
        destCard.setBackground(Util.round(C.PANEL2, C.LINE, dpx(12)));
        destCard.setPadding(dpx(12), dpx(10), dpx(12), dpx(10));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        destName = new TextView(this);
        destName.setTextColor(C.AMBER);
        destName.setTextSize(12);
        destName.setTypeface(Typeface.DEFAULT_BOLD);
        destName.setMaxLines(1);
        destName.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(destName, new LinearLayout.LayoutParams(0, WC, 1f));

        TextView clear = new TextView(this);
        clear.setText("CLEAR");
        clear.setTextColor(C.DIM);
        clear.setTextSize(9);
        clear.setTypeface(Typeface.DEFAULT_BOLD);
        clear.setPadding(dpx(12), dpx(4), 0, dpx(4));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                map.clearDestination();
                updateDest();
                Toast.makeText(MainActivity.this, "Destination cleared", Toast.LENGTH_SHORT).show();
            }
        });
        top.addView(clear, new LinearLayout.LayoutParams(WC, WC));
        destCard.addView(top, new LinearLayout.LayoutParams(MP, WC));

        destInfo = new TextView(this);
        destInfo.setTextColor(C.DIM);
        destInfo.setTextSize(10);
        destInfo.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        destInfo.setPadding(0, dpx(3), 0, 0);
        destCard.addView(destInfo, new LinearLayout.LayoutParams(MP, WC));

        // alert on the route, with a detour button
        alertRow = new LinearLayout(this);        alertRow.setOrientation(LinearLayout.HORIZONTAL);
        alertRow.setGravity(Gravity.CENTER_VERTICAL);
        alertRow.setPadding(0, dpx(6), 0, 0);

        routeAlert = new TextView(this);
        routeAlert.setTextColor(C.AMBER);
        routeAlert.setTextSize(10);
        routeAlert.setMaxLines(2);
        alertRow.addView(routeAlert, new LinearLayout.LayoutParams(0, WC, 1f));

        detourBtn = new TextView(this);
        detourBtn.setText("DETOUR");
        detourBtn.setGravity(Gravity.CENTER);
        detourBtn.setTextSize(9);
        detourBtn.setTextColor(C.BG);
        detourBtn.setTypeface(Typeface.DEFAULT_BOLD);
        detourBtn.setLetterSpacing(0.08f);
        detourBtn.setPadding(dpx(10), dpx(6), dpx(10), dpx(6));
        detourBtn.setBackground(Util.round(C.AMBER, 0, dpx(7)));
        detourBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                map.detour();
            }
        });
        alertRow.addView(detourBtn, new LinearLayout.LayoutParams(WC, WC));
        alertRow.setVisibility(View.GONE);
        alertRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Report r = map.routeAlert();
                if (r != null) {
                    map.select(r);
                    updateSel();
                }
            }
        });
        destCard.addView(alertRow, new LinearLayout.LayoutParams(MP, WC));

        // report card: what the tapped marker is
        selCard = new LinearLayout(this);
        selCard.setOrientation(LinearLayout.VERTICAL);
        selCard.setBackground(Util.round(C.PANEL2, C.CYAN, dpx(12)));
        selCard.setPadding(dpx(12), dpx(10), dpx(12), dpx(10));

        LinearLayout selTop = new LinearLayout(this);
        selTop.setOrientation(LinearLayout.HORIZONTAL);
        selTop.setGravity(Gravity.CENTER_VERTICAL);

        selName = new TextView(this);
        selName.setTextColor(C.CYAN);
        selName.setTextSize(12);
        selName.setTypeface(Typeface.DEFAULT_BOLD);
        selName.setMaxLines(1);
        selName.setEllipsize(TextUtils.TruncateAt.END);
        selTop.addView(selName, new LinearLayout.LayoutParams(0, WC, 1f));

        TextView selClose = new TextView(this);
        selClose.setText("\u2715");
        selClose.setTextColor(C.DIM);
        selClose.setTextSize(12);
        selClose.setPadding(dpx(12), 0, 0, 0);
        selClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                map.clearSelection();
                updateSel();
            }
        });
        selTop.addView(selClose, new LinearLayout.LayoutParams(WC, WC));
        selCard.addView(selTop, new LinearLayout.LayoutParams(MP, WC));

        selInfo = new TextView(this);
        selInfo.setTextColor(C.DIM);
        selInfo.setTextSize(10);
        selInfo.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        selInfo.setPadding(0, dpx(3), 0, 0);
        selCard.addView(selInfo, new LinearLayout.LayoutParams(MP, WC));

        selNote = new TextView(this);
        selNote.setTextColor(C.TEXT);
        selNote.setTextSize(10);
        selNote.setPadding(0, dpx(4), 0, 0);
        selNote.setVisibility(View.GONE);
        selCard.addView(selNote, new LinearLayout.LayoutParams(MP, WC));

        TextView selGo = new TextView(this);
        selGo.setText("ROUTE HERE");
        selGo.setGravity(Gravity.CENTER);
        selGo.setTextSize(9);
        selGo.setTextColor(C.BG);
        selGo.setTypeface(Typeface.DEFAULT_BOLD);
        selGo.setLetterSpacing(0.08f);
        selGo.setPadding(dpx(10), dpx(6), dpx(10), dpx(6));
        selGo.setBackground(Util.round(C.CYAN, 0, dpx(7)));
        selGo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Report r = map.selected();
                if (r == null) return;
                if (st.hasFix && Util.dist(st.lat, st.lon, r.lat, r.lon) < 40) {
                    map.clearSelection();
                    updateSel();
                    Toast.makeText(MainActivity.this, "You are at this report",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                map.setDestination(r.lat, r.lon, r.name());
                map.clearSelection();
                updateDest();
                updateSel();
            }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(WC, WC);
        glp.topMargin = dpx(8);
        selCard.addView(selGo, glp);
        selCard.setVisibility(View.GONE);

        destCard.setVisibility(View.GONE);
        LinearLayout bottomCol = new LinearLayout(this);
        bottomCol.setOrientation(LinearLayout.VERTICAL);
        bottomCol.addView(selCard, new LinearLayout.LayoutParams(MP, WC));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MP, WC);
        dlp.topMargin = dpx(8);
        bottomCol.addView(destCard, dlp);
        FrameLayout.LayoutParams colLp = new FrameLayout.LayoutParams(MP, WC);
        colLp.gravity = Gravity.BOTTOM;
        colLp.setMargins(dpx(12), 0, dpx(72), dpx(12));
        f.addView(bottomCol, colLp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        String[] labels = {"+", "\u2212", "\u25CE"};
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView b = new TextView(this);
            b.setText(labels[i]);
            b.setGravity(Gravity.CENTER);
            b.setTextSize(17);
            b.setTextColor(C.TEXT);
            b.setBackground(Util.round(C.PANEL2, C.LINE, dpx(10)));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (k == 0) map.zoomIn();
                    else if (k == 1) map.zoomOut();
                    else map.recenter();
                }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dpx(44), dpx(44));
            blp.bottomMargin = dpx(8);
            col.addView(b, blp);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dpx(44), WC);
        lp.gravity = Gravity.RIGHT | Gravity.BOTTOM;
        lp.setMargins(0, 0, dpx(12), dpx(44));
        f.addView(col, lp);
        return f;
    }

    private void searchDestination() {
        final String q = destInput.getText().toString().trim();
        if (q.length() < 2) {
            Toast.makeText(this, "Type a place, or lat,lon", Toast.LENGTH_SHORT).show();
            return;
        }
        hideKeys();
        double[] ll = Geo.coords(q);
        if (ll != null) {
            map.setDestination(ll[0], ll[1], "Dropped pin");
            updateDest();
            return;
        }
        Toast.makeText(this, "Searching\u2026", Toast.LENGTH_SHORT).show();
        Geo.search(q, new Geo.Callback() {
            @Override
            public void onPlace(double lat, double lon, String name) {
                map.setDestination(lat, lon, name);
                destInput.setText(name);
                updateDest();
            }

            @Override
            public void onFail() {
                Toast.makeText(MainActivity.this, "Place not found. Check the name, or type lat,lon.",
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void hideKeys() {
        destInput.clearFocus();
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(destInput.getWindowToken(), 0);
    }

    /** Report card for the marker the user tapped. */
    private void updateSel() {
        if (selCard == null) return;
        Report r = map.selected();
        if (r == null) {
            selCard.setVisibility(View.GONE);
            return;
        }
        selCard.setVisibility(View.VISIBLE);
        selName.setText(r.name());
        String info = (st.hasFix
                ? Util.distText(Util.dist(st.lat, st.lon, r.lat, r.lon)) + " \u00b7 " : "")
                + Util.ago(r.ts) + " \u00b7 "
                + (r.type == Report.ALPR ? "fixed camera" : "live report")
                + (r.author != null && r.author.length() > 0 ? " \u00b7 by " + r.author : "");
        selInfo.setText(info);
        if (r.note != null && r.note.length() > 0) {
            selNote.setText(r.note);
            selNote.setVisibility(View.VISIBLE);
        } else {
            selNote.setVisibility(View.GONE);
        }
    }

    /** Live distance, ETA and direction to the destination. */
    private void updateDest() {
        if (destCard == null) return;
        if (!map.hasDest()) {
            destCard.setVisibility(View.GONE);
            return;
        }
        destCard.setVisibility(View.VISIBLE);
        destName.setText(map.destLabel());
        if (!st.hasFix) {
            destInfo.setText("Waiting for GPS");
            alertRow.setVisibility(View.GONE);
            return;
        }
        String dir = Util.compass(Util.bearing(st.lat, st.lon, map.destLat(), map.destLon()));
        if (map.hasRoute()) {
            double mins = map.routeMinutes();
            String eta = mins < 1 ? "under 1 min" : Math.round(mins) + " min";
            destInfo.setText(Util.distText(map.routeMetres()) + " \u00b7 " + eta + " \u00b7 "
                    + dir + " \u00b7 road route");
        } else if (map.isRouting()) {
            destInfo.setText("Finding the road route\u2026");
        } else if (map.routeError() != null) {
            destInfo.setText(map.routeError() + " \u00b7 straight line "
                    + Util.distText(map.destMetres()));
        } else {
            destInfo.setText(Util.distText(map.destMetres()) + " \u00b7 straight line");
        }

        Report alert = map.routeAlert();
        int n = map.alertsOnRoute();
        if (alert == null) {
            alertRow.setVisibility(View.GONE);
        } else {
            alertRow.setVisibility(View.VISIBLE);
            String t = "ALERT \u00b7 " + alert.name() + " "
                    + Util.distText(Util.dist(st.lat, st.lon, alert.lat, alert.lon)) + " on route";
            if (n > 1) t += " \u00b7 " + (n - 1) + " more";
            routeAlert.setText(t);
            detourBtn.setEnabled(!map.isRouting());
            detourBtn.setAlpha(map.isRouting() ? 0.4f : 1f);
        }
    }

    private void show(int idx) {
        if (idx < 0 || idx > 5) return;
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setTextColor(i == idx ? C.CYAN : C.DIM);
        }
        content.removeAllViews();
        View v = screens[idx];
        if (v != null) content.addView(v, new FrameLayout.LayoutParams(MP, MP));
        if (idx == 1) map.refresh();
        if (flock != null) {
            if (idx == 2) flock.onShown();
            else flock.onHidden();
        }
        if (idx == 3) reports.refresh();
    }

    /** Open the map tab with this point as the destination. */
    public void openOnMap(double lat, double lon, String label) {
        map.setDestination(lat, lon, label);
        show(1);
    }

    private void checkAlert() {
        if (!st.hasFix) return;
        Report n = store.nearest(st.lat, st.lon);
        if (n == null) return;
        double d = Util.dist(st.lat, st.lon, n.lat, n.lon);
        long now = System.currentTimeMillis();
        if (d < 450 && !n.id.equals(lastAlertId) && now - lastAlertAt > 15000) {
            lastAlertId = n.id;
            lastAlertAt = now;
            try {
                Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                if (v != null) v.vibrate(new long[]{0, 180, 90, 180}, -1);
            } catch (Exception ignored) {
            }
            try {
                if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70);
                tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 260);
            } catch (Exception ignored) {
            }
        }
    }

    private void askPermissions() {
        ArrayList<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
            need.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.READ_PHONE_STATE);
        }
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        startLocation();
    }

    private void startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) return;
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        try {
            Location last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (last != null) onLocationChanged(last);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, this,
                    Looper.getMainLooper());
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 2f, this,
                        Looper.getMainLooper());
            }
        } catch (Exception ignored) {
        }
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!st.hasFix) {
                    st.hasFix = true;
                    st.demo = true;
                    st.lat = 34.0522;
                    st.lon = -118.2437;
                }
            }
        }, 7000);
    }

    @Override
    public void onLocationChanged(Location l) {
        st.lat = l.getLatitude();
        st.lon = l.getLongitude();
        st.hasFix = true;
        st.demo = false;
        st.accuracy = l.getAccuracy();
        st.lastFixMs = System.currentTimeMillis();
        if (l.hasSpeed()) st.speedMps = l.getSpeed();
        Bundle sat = l.getExtras();
        if (sat != null && sat.containsKey("satellites")) {
            int n = sat.getInt("satellites", 0);
            if (n > 0) st.sats = n;
        }
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (radio != null) radio.shutdown();
        if (tone != null) {
            try {
                tone.release();
            } catch (Exception ignored) {
            }
            tone = null;
        }
        super.onDestroy();
    }
}
