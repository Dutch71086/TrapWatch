package com.trapwatch;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Optional account sign-in through Supabase Auth (email and password).
 * Sign-in is not required to read or add reports.
 */
public class Auth {

    public interface Callback {
        void onDone(boolean ok, String message);
    }

    private static Auth instance;

    private final Context ctx;
    private final SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final String authUrl; // null when no backend is configured
    private final String key;
    private volatile String accessToken = "";
    private volatile String refreshToken = "";
    private volatile String userId = "";
    private volatile String email = "";

    private Auth(Context c) {
        ctx = c.getApplicationContext();
        prefs = ctx.getSharedPreferences("auth", Context.MODE_PRIVATE);
        String base = BuildConfig.SUPABASE_URL == null ? "" : BuildConfig.SUPABASE_URL.trim();
        String k = BuildConfig.SUPABASE_KEY == null ? "" : BuildConfig.SUPABASE_KEY.trim();
        if (base.length() > 0 && k.length() > 0) {
            while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            if (!base.startsWith("http")) base = "https://" + base;
            authUrl = base + "/auth/v1";
            key = k;
        } else {
            authUrl = null;
            key = "";
        }
        accessToken = prefs.getString("access_token", "");
        refreshToken = prefs.getString("refresh_token", "");
        userId = prefs.getString("user_id", "");
        email = prefs.getString("email", "");
    }

    public static synchronized Auth get(Context c) {
        if (instance == null) instance = new Auth(c);
        return instance;
    }

    /** True when a backend URL and key are in this build. */
    public boolean available() {
        return authUrl != null;
    }

    public boolean signedIn() {
        return accessToken.length() > 0 && userId.length() > 0 && email.length() > 0;
    }

    public String email() {
        return email;
    }

    public String userId() {
        return userId;
    }

    public String token() {
        return accessToken;
    }

    public void signUp(final String mail, final String password, final Callback cb) {
        if (!available()) {
            cb.onDone(false, "Accounts need a backend in this build");
            return;
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("email", mail);
                    body.put("password", password);
                    HttpResult res = request("POST", authUrl + "/signup", body.toString(), null);
                    if (res.code == 200) {
                        JSONObject o = res.json();
                        if (o.optString("access_token", "").length() > 0) {
                            saveSession(o);
                            done(cb, true, "Account created. You are signed in.");
                        } else {
                            done(cb, true, "Account created. Check your email to confirm, then sign in.");
                        }
                    } else {
                        done(cb, false, errorText(res, "Could not create the account"));
                    }
                } catch (Exception e) {
                    done(cb, false, "No connection. Check internet.");
                }
            }
        });
    }

    public void signIn(final String mail, final String password, final Callback cb) {
        if (!available()) {
            cb.onDone(false, "Accounts need a backend in this build");
            return;
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("email", mail);
                    body.put("password", password);
                    HttpResult res = request("POST", authUrl + "/token?grant_type=password",
                            body.toString(), null);
                    if (res.code == 200) {
                        JSONObject o = res.json();
                        if (o.optString("access_token", "").length() == 0) {
                            done(cb, false, "Sign in failed. Check email and password.");
                            return;
                        }
                        saveSession(o);
                        done(cb, true, "Signed in as " + email);
                    } else {
                        done(cb, false, errorText(res, "Sign in failed. Check email and password."));
                    }
                } catch (Exception e) {
                    done(cb, false, "No connection. Check internet.");
                }
            }
        });
    }

    public void signOut(final Callback cb) {
        final String old = accessToken;
        clearSession();
        if (!available() || old.length() == 0) {
            if (cb != null) cb.onDone(true, "Signed out");
            return;
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    request("POST", authUrl + "/logout", "", old);
                } catch (Exception ignored) {
                }
                if (cb != null) done(cb, true, "Signed out");
            }
        });
    }

    /**
     * Refresh the session token from a background thread. Returns the new token,
     * or null when there is no signed-in session to refresh.
     */
    public synchronized String refreshBlocking() {
        String rt = refreshToken;
        if (!available() || rt.length() == 0) return null;
        try {
            JSONObject body = new JSONObject();
            body.put("refresh_token", rt);
            HttpResult res = request("POST", authUrl + "/token?grant_type=refresh_token",
                    body.toString(), null);
            if (res.code != 200) return null;
            JSONObject o = res.json();
            if (o.optString("access_token", "").length() == 0) return null;
            saveSession(o);
            return accessToken;
        } catch (Exception e) {
            return null;
        }
    }

    private void saveSession(JSONObject o) throws Exception {
        accessToken = o.optString("access_token", accessToken);
        refreshToken = o.optString("refresh_token", refreshToken);
        JSONObject user = o.optJSONObject("user");
        if (user != null) {
            String id = user.optString("id", "");
            String mail = user.optString("email", "");
            if (id.length() > 0) userId = id;
            if (mail.length() > 0) email = mail;
        }
        prefs.edit()
                .putString("access_token", accessToken)
                .putString("refresh_token", refreshToken)
                .putString("user_id", userId)
                .putString("email", email)
                .apply();
    }

    private void clearSession() {
        accessToken = "";
        refreshToken = "";
        userId = "";
        email = "";
        prefs.edit().clear().apply();
    }

    private void done(final Callback cb, final boolean ok, final String msg) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (cb != null) cb.onDone(ok, msg);
            }
        });
    }

    private static class HttpResult {
        int code;
        String body;

        JSONObject json() {
            try {
                return new JSONObject(body);
            } catch (Exception e) {
                return new JSONObject();
            }
        }
    }

    private String errorText(HttpResult res, String fallback) {
        JSONObject o = res.json();
        String m = o.optString("error_description", "");
        if (m.length() == 0) m = o.optString("msg", "");
        if (m.length() == 0) m = o.optString("message", "");
        return m.length() > 0 ? m : fallback;
    }

    private HttpResult request(String method, String spec, String jsonBody, String bearer)
            throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(spec).openConnection();
            conn.setConnectTimeout(9000);
            conn.setReadTimeout(9000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestMethod(method);
            conn.setRequestProperty("apikey", key);
            if (bearer != null && bearer.length() > 0) {
                conn.setRequestProperty("Authorization", "Bearer " + bearer);
            } else if (key.startsWith("eyJ")) {
                conn.setRequestProperty("Authorization", "Bearer " + key);
            }
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", "TrapWatch/1.6 (Android app)");
            conn.setDoOutput(true);
            OutputStream out = conn.getOutputStream();
            out.write(jsonBody.getBytes("UTF-8"));
            out.close();
            HttpResult r = new HttpResult();
            r.code = conn.getResponseCode();
            InputStream in = r.code >= 200 && r.code < 300
                    ? conn.getInputStream() : conn.getErrorStream();
            r.body = in == null ? "" : read(in);
            return r;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }
}
