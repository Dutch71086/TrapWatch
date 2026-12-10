package com.trapwatch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.Locale;

/** Live sweep screen: speed, nearby reports, local RF level. */
public class RadarScreen extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final State st;
    private final Store store;
    private final Path tri = new Path();
    private final RectF bar = new RectF();
    private final RectF badge = new RectF();

    public RadarScreen(Context c, State st, Store store) {
        super(c);
        this.st = st;
        this.store = store;
        setBackgroundColor(C.BG);
    }

    public void refresh() {
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float d = Util.dp(getContext(), 1f);
        float cx = w / 2f;
        float cy = h * 0.42f;
        float R = Math.min(w * 0.44f, h * 0.30f);

        // --- rings and crosshair ---
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * d);
        for (int i = 1; i <= 4; i++) {
            p.setColor(i == 4 ? 0xFF20404C : C.LINE);
            cv.drawCircle(cx, cy, R * i / 4f, p);
        }
        p.setColor(0xFF15212D);
        cv.drawLine(cx - R, cy, cx + R, cy, p);
        cv.drawLine(cx, cy - R, cx, cy + R, p);

        // --- sweep ---
        float ang = (SystemClock.uptimeMillis() / 8f) % 360f;
        SweepGradient sg = new SweepGradient(cx, cy,
                new int[]{0x0000E5FF, 0x5500E5FF, 0x0000E5FF},
                new float[]{0.0f, 0.10f, 0.18f});
        Matrix m = new Matrix();
        m.setRotate(ang, cx, cy);
        sg.setLocalMatrix(m);
        p.setStyle(Paint.Style.FILL);
        p.setShader(sg);
        cv.drawCircle(cx, cy, R, p);
        p.setShader(null);

        // --- compass ---
        p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(9 * d);
        p.setColor(C.DIM);
        cv.drawText("N", cx, cy - R - 6 * d, p);

        // --- own position ---
        p.setColor(C.CYAN);
        tri.reset();
        tri.moveTo(cx, cy - 9 * d);
        tri.lineTo(cx - 7 * d, cy + 7 * d);
        tri.lineTo(cx + 7 * d, cy + 7 * d);
        tri.close();
        cv.drawPath(tri, p);

        // --- blips ---
        long now = System.currentTimeMillis();
        Report nearest = null;
        double nearestD = Double.MAX_VALUE;
        float nbx = 0, nby = 0;
        for (Report r : store.reports) {
            if (!r.fresh(now)) continue;
            double dm = Util.dist(st.lat, st.lon, r.lat, r.lon);
            if (dm > 1500) continue;
            double brg = Math.toRadians(Util.bearing(st.lat, st.lon, r.lat, r.lon));
            float rr = (float) (dm / 1500.0 * R);
            float bx = cx + (float) (Math.sin(brg) * rr);
            float by = cy - (float) (Math.cos(brg) * rr);
            int col = r.color();
            p.setColor((col & 0x00FFFFFF) | 0x33000000);
            cv.drawCircle(bx, by, 13 * d, p);
            p.setColor(col);
            cv.drawCircle(bx, by, 4.5f * d, p);
            p.setColor(0xFFFFFFFF);
            cv.drawCircle(bx, by, 1.6f * d, p);
            if (dm < nearestD) {
                nearestD = dm;
                nearest = r;
                nbx = bx;
                nby = by;
            }
        }
        if (nearest != null && nearestD < 900) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * d);
            p.setColor(nearest.color());
            double pulse = (SystemClock.uptimeMillis() % 1200) / 1200.0;
            cv.drawCircle(nbx, nby, (float) (9 + pulse * 26) * d, p);
            p.setStyle(Paint.Style.FILL);
        }

        // --- speed block ---
        float pad = 18 * d;
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        p.setTextSize(9 * d);
        p.setColor(C.DIM);
        cv.drawText("SPEED", pad, 22 * d, p);

        String mph = String.valueOf(st.mph());
        p.setTextSize(44 * d);
        p.setColor(st.hasFix ? C.TEXT : C.DIM);
        cv.drawText(mph, pad - 2 * d, 64 * d, p);
        float numW = p.measureText(mph);
        p.setTextSize(11 * d);
        p.setColor(C.DIM);
        cv.drawText("mph", pad + numW + 5 * d, 64 * d, p);
        p.setTextSize(10 * d);
        cv.drawText(st.kmh() + " km/h", pad, 82 * d, p);

        // --- status block ---
        p.setTextAlign(Paint.Align.RIGHT);
        p.setTextSize(9 * d);
        p.setColor(C.DIM);
        cv.drawText("RANGE 1.5 KM", w - pad, 22 * d, p);
        p.setColor(st.hasFix ? (st.demo ? C.AMBER : C.GREEN) : C.DIM);
        cv.drawText(st.hasFix ? (st.demo ? "DEMO FEED" : "GPS LOCK") : "NO FIX", w - pad, 36 * d, p);
        p.setTextAlign(Paint.Align.LEFT);

        // --- nearest badge ---
        if (nearest != null) {
            double dm = Util.dist(st.lat, st.lon, nearest.lat, nearest.lon);
            if (dm < 500) {
                int col = nearest.color();
                float top = h - 126 * d;
                badge.set(pad, top, w - pad, top + 34 * d);
                p.setColor((col & 0x00FFFFFF) | 0x22000000);
                cv.drawRoundRect(badge, 8 * d, 8 * d, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.5f * d);
                p.setColor(col);
                cv.drawRoundRect(badge, 8 * d, 8 * d, p);
                p.setStyle(Paint.Style.FILL);
                p.setTextSize(12 * d);
                p.setColor(col);
                cv.drawText(nearest.name().toUpperCase(Locale.US), pad + 10 * d, top + 22 * d, p);
                p.setTextAlign(Paint.Align.RIGHT);
                p.setColor(C.TEXT);
                cv.drawText(Util.distText(dm), w - pad - 10 * d, top + 22 * d, p);
                p.setTextAlign(Paint.Align.LEFT);
            }
        }

        // --- RF meter ---
        float bw = w - 2 * pad;
        float by0 = h - 52 * d;
        bar.set(pad, by0, pad + bw, by0 + 8 * d);
        p.setColor(C.PANEL2);
        cv.drawRoundRect(bar, 4 * d, 4 * d, p);
        int lvl = Math.max(0, Math.min(100, st.rfPercent));
        if (lvl > 0) {
            bar.right = pad + Math.max(6 * d, bw * lvl / 100f);
            p.setColor(lvl > 85 ? C.RED : lvl > 60 ? C.AMBER : C.GREEN);
            cv.drawRoundRect(bar, 4 * d, 4 * d, p);
        }
        p.setTextSize(8.5f * d);
        p.setColor(C.DIM);
        cv.drawText("LOCAL RF  " + lvl + "%   " + Rf.source, pad, by0 - 6 * d, p);
        p.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("Wi-Fi / cell signal only — not radar", w - pad, by0 + 20 * d, p);
        p.setTextAlign(Paint.Align.LEFT);
    }
}
