package com.trapwatch;

import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/** File a report and list the reports near you. */
public class ReportScreen extends LinearLayout {

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final MainActivity act;
    private final Store store;
    private final Auth auth;
    private final TextView[] chips = new TextView[6];
    private final LinearLayout list;
    private final TextView posLine;
    private final TextView acctLine;
    private final TextView acctBtn;
    private final EditText note;
    private int type = Report.SPEED_TRAP;
    private int shownCount = -1;

    public ReportScreen(MainActivity a) {
        super(a);
        act = a;
        store = Store.get(a);
        auth = Auth.get(a);
        setOrientation(VERTICAL);
        setBackgroundColor(C.BG);
        setPadding(dpx(16), dpx(14), dpx(16), 0);

        TextView title = new TextView(a);
        title.setText("FILE A REPORT");
        title.setTextColor(C.TEXT);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.1f);
        addView(title);

        TextView sub = new TextView(a);
        sub.setText(Sync.get(a, store).enabled()
                ? "Uses your live position. Shared with all TrapWatch phones."
                : "Uses your live position. Saved on this phone.");
        sub.setTextColor(C.DIM);
        sub.setTextSize(11);
        sub.setPadding(0, dpx(4), 0, dpx(10));
        addView(sub);

        // optional account row
        LinearLayout acctRow = new LinearLayout(a);
        acctRow.setOrientation(HORIZONTAL);
        acctRow.setGravity(Gravity.CENTER_VERTICAL);
        acctRow.setPadding(0, 0, 0, dpx(10));

        acctLine = new TextView(a);
        acctLine.setTextColor(C.DIM);
        acctLine.setTextSize(10);
        acctLine.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        acctRow.addView(acctLine, new LinearLayout.LayoutParams(0, WC, 1f));

        acctBtn = new TextView(a);
        acctBtn.setText("SIGN IN");
        acctBtn.setGravity(Gravity.CENTER);
        acctBtn.setTextSize(10);
        acctBtn.setTextColor(C.BG);
        acctBtn.setTypeface(Typeface.DEFAULT_BOLD);
        acctBtn.setLetterSpacing(0.08f);
        acctBtn.setPadding(dpx(12), dpx(7), dpx(12), dpx(7));
        acctBtn.setBackground(Util.round(C.CYAN, 0, dpx(8)));
        acctBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (auth.signedIn()) {
                    auth.signOut(new Auth.Callback() {
                        @Override
                        public void onDone(boolean ok, String message) {
                            Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                            refreshAccount();
                        }
                    });
                } else {
                    showAccountDialog();
                }
            }
        });
        acctRow.addView(acctBtn, new LinearLayout.LayoutParams(WC, WC));
        addView(acctRow, new LinearLayout.LayoutParams(MP, WC));
        refreshAccount();

        // type grid, 2 columns
        LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(VERTICAL);
        addView(rows, new LinearLayout.LayoutParams(MP, WC));

        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(HORIZONTAL);
            for (int c = 0; c < 2; c++) {
                final int idx = r * 2 + c;
                TextView chip = new TextView(a);
                chip.setText(Report.NAMES[idx]);
                chip.setGravity(Gravity.CENTER);
                chip.setTextSize(11);
                chip.setTypeface(Typeface.DEFAULT_BOLD);
                chip.setPadding(dpx(4), dpx(12), dpx(4), dpx(12));
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        type = idx;
                        paintChips();
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WC, 1f);
                lp.setMargins(dpx(3), dpx(3), dpx(3), dpx(3));
                row.addView(chip, lp);
                chips[idx] = chip;
            }
            rows.addView(row, new LinearLayout.LayoutParams(MP, WC));
        }
        paintChips();

        note = new EditText(a);
        note.setHint("Note (optional) — e.g. black SUV, laser");
        note.setHintTextColor(C.DIM);
        note.setTextColor(C.TEXT);
        note.setTextSize(12);
        note.setMaxLines(3);
        note.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        note.setPadding(dpx(12), dpx(10), dpx(12), dpx(10));
        note.setBackground(Util.round(C.PANEL2, C.LINE, dpx(10)));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MP, WC);
        nlp.topMargin = dpx(10);
        addView(note, nlp);

        TextView submit = new TextView(a);
        submit.setText("SUBMIT REPORT");
        submit.setGravity(Gravity.CENTER);
        submit.setTextColor(C.BG);
        submit.setTextSize(13);
        submit.setTypeface(Typeface.DEFAULT_BOLD);
        submit.setLetterSpacing(0.1f);
        submit.setPadding(0, dpx(14), 0, dpx(14));
        submit.setBackground(Util.round(C.CYAN, 0, dpx(10)));
        submit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submit();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MP, WC);
        slp.topMargin = dpx(10);
        addView(submit, slp);

        posLine = new TextView(a);
        posLine.setText("POS  waiting for GPS");
        posLine.setTextColor(C.DIM);
        posLine.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        posLine.setTextSize(9);
        posLine.setPadding(0, dpx(10), 0, dpx(12));
        addView(posLine);

        TextView head = new TextView(a);
        head.setText("RECENT NEAR YOU");
        head.setTextColor(C.CYAN);
        head.setTextSize(10);
        head.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        head.setLetterSpacing(0.16f);
        head.setPadding(0, 0, 0, dpx(8));
        addView(head);

        ScrollView scroll = new ScrollView(a);
        scroll.setClipToPadding(false);
        list = new LinearLayout(a);
        list.setOrientation(VERTICAL);
        scroll.addView(list, new LinearLayout.LayoutParams(MP, WC));
        addView(scroll, new LinearLayout.LayoutParams(MP, 0, 1f));

        populate();
    }

    private int dpx(float v) {
        return Math.round(Util.dp(getContext(), v));
    }

    private void refreshAccount() {
        if (acctLine == null) return;
        if (!auth.available()) {
            acctLine.setText("Accounts off in this build");
            acctBtn.setVisibility(GONE);
            return;
        }
        acctBtn.setVisibility(VISIBLE);
        if (auth.signedIn()) {
            acctLine.setText("Signed in as " + auth.email());
            acctBtn.setText("SIGN OUT");
            acctBtn.setBackground(Util.round(C.PANEL2, C.LINE, dpx(8)));
            acctBtn.setTextColor(C.TEXT);
        } else {
            acctLine.setText("Not signed in (optional)");
            acctBtn.setText("SIGN IN");
            acctBtn.setBackground(Util.round(C.CYAN, 0, dpx(8)));
            acctBtn.setTextColor(C.BG);
        }
    }

    /** Small sign-in / sign-up box. Accounts are optional. */
    private void showAccountDialog() {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        int pad = dpx(18);
        box.setPadding(pad, dpx(8), pad, 0);

        final EditText mail = new EditText(getContext());
        mail.setHint("Email");
        mail.setHintTextColor(C.DIM);
        mail.setTextColor(C.TEXT);
        mail.setSingleLine(true);
        mail.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        box.addView(mail, new LinearLayout.LayoutParams(MP, WC));

        final EditText pass = new EditText(getContext());
        pass.setHint("Password (at least 6 characters)");
        pass.setHintTextColor(C.DIM);
        pass.setTextColor(C.TEXT);
        pass.setSingleLine(true);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(pass, new LinearLayout.LayoutParams(MP, WC));

        final TextView msg = new TextView(getContext());
        msg.setTextColor(C.DIM);
        msg.setTextSize(11);
        msg.setPadding(0, dpx(6), 0, 0);
        box.addView(msg, new LinearLayout.LayoutParams(MP, WC));

        final android.app.AlertDialog[] holder = new android.app.AlertDialog[1];
        final Runnable signIn = new Runnable() {
            @Override
            public void run() {
                String e = mail.getText().toString().trim();
                String p = pass.getText().toString();
                if (e.length() < 3 || p.length() < 6) {
                    msg.setText("Add an email and a password of 6 or more characters.");
                    return;
                }
                msg.setText("Please wait\u2026");
                auth.signIn(e, p, new Auth.Callback() {
                    @Override
                    public void onDone(boolean ok, String message) {
                        Toast.makeText(getContext(), message, Toast.LENGTH_LONG).show();
                        refreshAccount();
                        if (ok && holder[0] != null) holder[0].dismiss();
                        else msg.setText(message);
                    }
                });
            }
        };
        final Runnable signUp = new Runnable() {
            @Override
            public void run() {
                String e = mail.getText().toString().trim();
                String p = pass.getText().toString();
                if (e.length() < 3 || p.length() < 6) {
                    msg.setText("Add an email and a password of 6 or more characters.");
                    return;
                }
                msg.setText("Please wait\u2026");
                auth.signUp(e, p, new Auth.Callback() {
                    @Override
                    public void onDone(boolean ok, String message) {
                        Toast.makeText(getContext(), message, Toast.LENGTH_LONG).show();
                        refreshAccount();
                        if (ok && auth.signedIn() && holder[0] != null) holder[0].dismiss();
                        else msg.setText(message);
                    }
                });
            }
        };

        final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(getContext())
                .setTitle("Account (optional)")
                .setView(box)
                .setNegativeButton("CANCEL", null)
                .setNeutralButton("CREATE ACCOUNT", null)
                .setPositiveButton("SIGN IN", null)
                .create();
        holder[0] = dialog;
        dialog.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface d) {
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                        .setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                signIn.run();
                            }
                        });
                dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)
                        .setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                signUp.run();
                            }
                        });
            }
        });
        dialog.show();
    }

    private void paintChips() {
        for (int i = 0; i < chips.length; i++) {
            boolean on = i == type;
            int col = Report.COLORS[i];
            chips[i].setTextColor(on ? C.BG : C.TEXT);
            chips[i].setBackground(Util.round(on ? col : C.PANEL2, on ? 0 : C.LINE, dpx(8)));
        }
    }

    private void submit() {
        if (!act.st.hasFix) {
            Toast.makeText(getContext(), "Waiting for a GPS fix", Toast.LENGTH_SHORT).show();
            return;
        }
        Report r = new Report();
        r.id = "u" + System.currentTimeMillis() + "-"
                + java.util.UUID.randomUUID().toString().substring(0, 8);
        r.type = type;
        r.lat = act.st.lat;
        r.lon = act.st.lon;
        r.ts = System.currentTimeMillis();
        r.note = note.getText().toString().trim();
        r.author = auth.signedIn() ? auth.email() : "";
        store.add(r);
        Sync.get(getContext(), store).push(r);
        note.setText("");
        populate();
        Toast.makeText(getContext(), r.name() + " added at your position",
                Toast.LENGTH_SHORT).show();
    }

    /** Called from the tick loop. */
    public void refresh() {
        posLine.setText(act.st.hasFix
                ? String.format(Locale.US, "POS %.5f, %.5f   %s",
                act.st.lat, act.st.lon, act.st.demo ? "DEMO" : "GPS")
                : "POS  waiting for GPS");
        refreshAccount();
        if (shownCount != store.reports.size()) populate();
    }

    private void populate() {
        list.removeAllViews();
        long now = System.currentTimeMillis();
        ArrayList<Report> near = new ArrayList<>();
        for (Report r : store.reports) {
            if (r.fresh(now)) near.add(r);
        }
        Collections.sort(near, new Comparator<Report>() {
            @Override
            public int compare(Report a, Report b) {
                double da = Util.dist(act.st.lat, act.st.lon, a.lat, a.lon);
                double db = Util.dist(act.st.lat, act.st.lon, b.lat, b.lon);
                return Double.compare(da, db);
            }
        });
        int n = 0;
        for (Report r : near) {
            if (n++ >= 10) break;
            list.addView(row(r));
        }
        if (near.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText("No fresh reports. Add the first one.");
            empty.setTextColor(C.DIM);
            empty.setTextSize(11);
            list.addView(empty);
        }
        shownCount = store.reports.size();
    }

    private View row(Report r) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpx(10), dpx(9), dpx(10), dpx(9));
        row.setBackground(Util.round(C.PANEL, 0, dpx(10)));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MP, WC);
        rp.bottomMargin = dpx(6);
        row.setLayoutParams(rp);

        View dot = new View(getContext());
        dot.setBackground(Util.round(r.color(), 0, dpx(5)));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dpx(10), dpx(10));
        dlp.rightMargin = dpx(10);
        row.addView(dot, dlp);

        LinearLayout col = new LinearLayout(getContext());
        col.setOrientation(VERTICAL);

        TextView t1 = new TextView(getContext());
        t1.setText(r.name());
        t1.setTextColor(C.TEXT);
        t1.setTextSize(12);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(t1);

        TextView t2 = new TextView(getContext());
        String sub = Util.distText(Util.dist(act.st.lat, act.st.lon, r.lat, r.lon))
                + " · " + Util.ago(r.ts);
        if (r.author != null && r.author.length() > 0) sub += " · by " + r.author;
        if (r.note != null && r.note.length() > 0) sub += " · " + r.note;
        t2.setText(sub);
        t2.setTextColor(C.DIM);
        t2.setTextSize(10);
        col.addView(t2);

        row.addView(col, new LinearLayout.LayoutParams(0, WC, 1f));
        return row;
    }
}
