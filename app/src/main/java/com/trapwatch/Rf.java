package com.trapwatch;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;

/**
 * Reads the local radio environment that a phone can actually measure:
 * Wi-Fi RSSI and cell signal. It does NOT detect police radar, laser,
 * or police radio traffic. Those need dedicated hardware.
 */
public final class Rf {

    public static String source = "none";

    private Rf() {}

    /** 0..100 activity level for the local Wi-Fi / cell signal. */
    public static int level(Context ctx) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                int rssi = wm.getConnectionInfo().getRssi();
                if (rssi < 0 && rssi > -100) {
                    source = "Wi-Fi " + rssi + " dBm";
                    return clamp((rssi + 95) * 100 / 55);
                }
            }
        } catch (Exception ignored) {
        }
        try {
            TelephonyManager tm = (TelephonyManager)
                    ctx.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) {
                if (Build.VERSION.SDK_INT >= 28) {
                    SignalStrength ss = tm.getSignalStrength();
                    if (ss != null) {
                        source = "Cell " + ss.getLevel() + "/4";
                        return clamp(ss.getLevel() * 22 + 5);
                    }
                } else {
                    source = "Cell only";
                    return 35;
                }
            }
        } catch (Exception ignored) {
        }
        source = "no radio data";
        return 0;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(100, v));
    }
}
