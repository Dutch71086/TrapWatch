package com.trapwatch;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** What the app can and cannot do, plus legal notes. */
public class InfoScreen extends ScrollView {

    public InfoScreen(Context c) {
        super(c);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpx(c, 20), dpx(c, 18), dpx(c, 20), dpx(c, 28));
        box.setBackgroundColor(C.BG);

        head(box, "SENSOR LIMITS");
        body(box, "TrapWatch is a community map with alerts. It is not a radar detector. "
                + "A phone radio cannot hear police radar, laser guns, ALPR cameras or police "
                + "radio traffic. Those need separate hardware, or a person on the ground.");

        head(box, "WHAT IT DOES");
        body(box, "• GPS speed and position.\n"
                + "• Radar sweep of saved reports within 1.5 km.\n"
                + "• Audio and vibration alert inside 450 m.\n"
                + "• OpenStreetMap view of every fresh report.\n"
                + "• Flock camera viewer: nearby ALPR camera locations from FlockLocations.com "
                + "and TrapWatch ALPR reports, with a map button for each.\n"
                + "• File a speed trap, police radar, ALPR camera, undercover unit, checkpoint "
                + "or RF source report from your position.");

        head(box, "THE RF BAR");
        body(box, "The RF bar shows the Wi-Fi and cell signal level at your phone. It moves "
                + "when you drive past towers and access points. It does not show police "
                + "transmissions. A phone has no receiver for those bands, and a hidden "
                + "transmitter can only be found with a spectrum analyser.");

        head(box, "ALPR / FLOCK CAMERAS");
        body(box, "Automatic licence plate readers look like normal cameras on poles and "
                + "overpasses. They give no signal a phone can sense. The FLOCK tab lists "
                + "cameras within 10 km from FlockLocations.com, a community database, plus "
                + "TrapWatch ALPR reports. Those reports stay for a year.\n\n"
                + "The viewer shows locations and directions only. Live camera video and "
                + "plate reads are not public, so the app cannot show them. Mapped coverage "
                + "is not complete. Data \u00a9 FlockLocations.com (CC BY 4.0).");

        head(box, "LEGAL");
        body(box, "Radar detectors are illegal in Virginia and Washington DC, and in most of "
                + "Canada. Radar jammers are illegal everywhere. Do not hold or use the phone "
                + "while you drive. Mount it and use voice or one tap. Check your local law "
                + "before you use this app.");

        head(box, "DATA");
        body(box, "Reports are shared with all TrapWatch phones through a shared database. "
                + "Accounts are optional: sign in with email to show your email on your "
                + "reports. Demo reports show until you add your own. Map tiles © OpenStreetMap "
                + "contributors. Tiles download over the network and are cached in memory.");

        head(box, "VERSION");
        body(box, "TrapWatch 1.6 · optional account · no analytics");

        addView(box);
    }

    private static int dpx(Context c, float v) {
        return Math.round(Util.dp(c, v));
    }

    private static void head(LinearLayout box, String text) {
        TextView t = new TextView(box.getContext());
        t.setText(text);
        t.setTextSize(10);
        t.setTextColor(C.CYAN);
        t.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        t.setLetterSpacing(0.18f);
        t.setPadding(0, dpx(box.getContext(), 18), 0, dpx(box.getContext(), 6));
        box.addView(t);
    }

    private static void body(LinearLayout box, String text) {
        TextView t = new TextView(box.getContext());
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(C.TEXT);
        t.setLineSpacing(dpx(box.getContext(), 4), 1f);
        box.addView(t);
    }
}
