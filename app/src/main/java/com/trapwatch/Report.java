package com.trapwatch;

import java.io.Serializable;

/** One community report. */
public class Report implements Serializable {

    public static final int SPEED_TRAP   = 0;
    public static final int POLICE_RADAR = 1;
    public static final int ALPR         = 2;
    public static final int UNDERCOVER   = 3;
    public static final int CHECKPOINT   = 4;
    public static final int RF_SOURCE    = 5;

    public static final String[] NAMES = {
            "Speed trap", "Police radar", "ALPR camera",
            "Undercover unit", "Checkpoint", "RF source"
    };

    public static final int[] COLORS = {
            C.AMBER, C.RED, C.VIOLET, C.CYAN, C.GREEN, 0xFFFF6E40
    };

    /** How long a report stays useful. */
    public static long lifeMs(int type) {
        switch (type) {
            case POLICE_RADAR: return 90L * 60 * 1000;
            case SPEED_TRAP:   return 2L * 60 * 60 * 1000;
            case UNDERCOVER:   return 4L * 60 * 60 * 1000;
            case CHECKPOINT:   return 3L * 60 * 60 * 1000;
            case RF_SOURCE:    return 6L * 60 * 60 * 1000;
            case ALPR:         return 365L * 24 * 60 * 60 * 1000;
            default:           return 2L * 60 * 60 * 1000;
        }
    }

    public String id = "";
    public int type = SPEED_TRAP;
    public double lat;
    public double lon;
    public long ts;
    public String note = "";
    /** Email of the signed-in user who added it, or empty for an anonymous report. */
    public String author = "";
    /** True when this report is on the shared backend (or is a local demo report). */
    public boolean synced = false;

    public boolean fresh(long now) {
        return now - ts <= lifeMs(type) && ts <= now + 60000;
    }

    public String name() {
        return type >= 0 && type < NAMES.length ? NAMES[type] : "Report";
    }

    public int color() {
        return type >= 0 && type < COLORS.length ? COLORS[type] : C.DIM;
    }
}
