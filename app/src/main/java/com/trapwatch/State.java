package com.trapwatch;

/** Live device state shared by the screens. */
public class State {
    public double lat = 34.0522;
    public double lon = -118.2437;
    public boolean hasFix = false;
    public boolean demo = false;
    public float speedMps = 0f;
    public float accuracy = 0f;
    public long lastFixMs = 0L;
    public int rfPercent = 0;
    /** Satellites used in the last GPS fix. */
    public int sats = 0;

    public int mph() {
        return Math.round(speedMps * 2.23694f);
    }

    public int kmh() {
        return Math.round(speedMps * 3.6f);
    }
}
