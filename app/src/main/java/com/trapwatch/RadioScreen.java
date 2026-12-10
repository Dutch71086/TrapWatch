package com.trapwatch;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.os.Vibrator;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Plays a live police scanner feed that the user supplies.
 * A phone has no police radio receiver, so there is no channel scan here.
 */
public class RadioScreen extends LinearLayout {

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final EditText url;
    private final TextView status;
    private final TextView ping;
    private final SharedPreferences prefs;
    private MediaPlayer player;
    private ToneGenerator tone;
    private boolean pingOnDrop = true;

    public RadioScreen(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setBackgroundColor(C.BG);
        prefs = c.getSharedPreferences("radio", Context.MODE_PRIVATE);

        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        addView(scroll, new LinearLayout.LayoutParams(MP, MP));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(VERTICAL);
        col.setPadding(dpx(16), dpx(14), dpx(16), dpx(16));
        scroll.addView(col, new LinearLayout.LayoutParams(MP, WC));

        TextView title = new TextView(c);
        title.setText("POLICE RADIO");
        title.setTextColor(C.TEXT);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.1f);
        col.addView(title);

        TextView sub = new TextView(c);
        sub.setText("A phone has no police radio receiver, so this screen cannot scan channels.\n"
                + "It plays a live feed that you add.");
        sub.setTextColor(C.DIM);
        sub.setTextSize(11);
        sub.setPadding(0, dpx(6), 0, dpx(14));
        col.addView(sub);

        url = new EditText(c);
        url.setHint("Feed URL (https://…)");
        url.setHintTextColor(C.DIM);
        url.setTextColor(C.TEXT);
        url.setTextSize(12);
        url.setSingleLine(true);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setPadding(dpx(12), dpx(11), dpx(12), dpx(11));
        url.setBackground(Util.round(C.PANEL2, C.LINE, dpx(10)));
        String saved = prefs.getString("feed", "");
        if (saved.length() > 0) url.setText(saved);
        col.addView(url, new LinearLayout.LayoutParams(MP, WC));

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MP, WC);
        rlp.topMargin = dpx(10);
        col.addView(row, rlp);

        TextView playBtn = new TextView(c);
        playBtn.setText("PLAY");
        style(playBtn, C.BG, C.CYAN);
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                play();
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, WC, 1f);
        plp.rightMargin = dpx(8);
        row.addView(playBtn, plp);

        TextView stopBtn = new TextView(c);
        stopBtn.setText("STOP");
        style(stopBtn, C.TEXT, C.PANEL2);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stop();
                setStatus("Stopped", C.DIM);
            }
        });
        row.addView(stopBtn, new LinearLayout.LayoutParams(0, WC, 1f));

        status = new TextView(c);
        status.setText("Stopped");
        status.setTextColor(C.DIM);
        status.setTextSize(10);
        status.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        status.setPadding(0, dpx(12), 0, dpx(6));
        col.addView(status);

        ping = new TextView(c);
        ping.setTextSize(10);
        ping.setTypeface(Typeface.DEFAULT_BOLD);
        ping.setPadding(0, dpx(8), 0, dpx(8));
        ping.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pingOnDrop = !pingOnDrop;
                paintPing();
            }
        });
        col.addView(ping);
        paintPing();

        TextView notes = new TextView(c);
        notes.setText("A phone receives Wi-Fi, cell, Bluetooth and GPS only.\n"
                + "Police radio uses 150-174 MHz, 450-470 MHz and 700/800 MHz.\n"
                + "Those bands need a scanner with an antenna.\n"
                + "Many police channels are digital and encrypted, so no feed has them.");
        notes.setTextColor(C.DIM);
        notes.setTextSize(10);
        notes.setLineSpacing(dpx(2), 1f);
        notes.setPadding(0, dpx(16), 0, dpx(10));
        col.addView(notes);

        TextView legal = new TextView(c);
        legal.setText("Use only a feed you are allowed to hear. Do not operate this while driving.");
        legal.setTextColor(C.AMBER);
        legal.setTextSize(10);
        legal.setPadding(0, 0, 0, dpx(10));
        col.addView(legal);
    }

    private int dpx(float v) {
        return Math.round(Util.dp(getContext(), v));
    }

    private void style(TextView t, int text, int fill) {
        t.setGravity(Gravity.CENTER);
        t.setTextSize(13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.1f);
        t.setTextColor(text);
        t.setPadding(0, dpx(13), 0, dpx(13));
        t.setBackground(Util.round(fill, fill == C.CYAN ? 0 : C.LINE, dpx(10)));
    }

    private void paintPing() {
        ping.setText("PING IF THE FEED DROPS: " + (pingOnDrop ? "ON" : "OFF"));
        ping.setTextColor(pingOnDrop ? C.GREEN : C.DIM);
    }

    private void setStatus(String text, int color) {
        status.setText(text);
        status.setTextColor(color);
    }

    private void play() {
        stop();
        final String u = url.getText().toString().trim();
        if (u.length() < 8 || !u.startsWith("http")) {
            setStatus("Add a feed URL that starts with http", C.AMBER);
            return;
        }
        prefs.edit().putString("feed", u).apply();
        setStatus("Connecting\u2026", C.AMBER);
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            player.setDataSource(u);
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    mp.start();
                    setStatus("LIVE \u00b7 feed playing", C.GREEN);
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    setStatus("Feed ended", C.DIM);
                    pingOnce();
                    release();
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    setStatus("Cannot play this feed (error " + what + ")", C.RED);
                    pingOnce();
                    release();
                    return true;
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            setStatus("Bad URL: " + e.getMessage(), C.RED);
            release();
        }
    }

    public void stop() {
        try {
            if (player != null && player.isPlaying()) player.stop();
        } catch (Exception ignored) {
        }
        release();
    }

    private void release() {
        try {
            if (player != null) player.release();
        } catch (Exception ignored) {
        }
        player = null;
    }

    private void pingOnce() {
        if (!pingOnDrop) return;
        try {
            Vibrator v = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(new long[]{0, 120, 80, 120}, -1);
        } catch (Exception ignored) {
        }
        try {
            if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 220);
        } catch (Exception ignored) {
        }
    }

    /** Called when the app closes. */
    public void shutdown() {
        stop();
        try {
            if (tone != null) tone.release();
        } catch (Exception ignored) {
        }
        tone = null;
    }
}
