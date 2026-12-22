package be.kamerplan.app;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Log;
import android.webkit.JavascriptInterface;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Houdt een back-upbestand gelijk dat de gebruiker zelf kiest, bijvoorbeeld in Google Drive.
 * Dat gaat via het bestandsvenster van Android: geen aanmelding en geen toegang tot andere bestanden.
 */
class Drive {
    static final int CREATE = 11, OPEN = 12;
    private static final int RW = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private static final int MAX = 20 << 20;
    private final MainActivity app;
    private final SharedPreferences prefs;
    private final ExecutorService work = Executors.newSingleThreadExecutor();

    Drive(MainActivity app) {
        this.app = app;
        prefs = app.getSharedPreferences("drive", Context.MODE_PRIVATE);
    }

    @JavascriptInterface
    public void create(String name) {
        ask(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE, name), CREATE);
    }

    @JavascriptInterface
    public void open() {
        ask(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), OPEN);
    }

    private void ask(Intent i, int code) {
        i.addCategory(Intent.CATEGORY_OPENABLE).addFlags(RW | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        app.runOnUiThread(() -> {
            try {
                app.startActivityForResult(i, code);
            } catch (ActivityNotFoundException e) {
                tell("err", null, null);
            }
        });
    }

    void picked(int code, Uri uri) {
        if (uri == null) {
            tell("cancel", null, null);
            return;
        }
        work.execute(() -> {
            try {
                app.getContentResolver().takePersistableUriPermission(uri, RW);
                String old = prefs.getString("uri", null);
                if (old != null && !old.equals(uri.toString())) release(old);
                prefs.edit().putString("uri", uri.toString()).apply();
                tell("picked", name(uri), code == CREATE ? "new" : "old");
            } catch (RuntimeException e) {
                Log.e("Kamerplan", "drive kiezen", e);
                tell("err", null, null);
            }
        });
    }

    private String name(Uri uri) {
        try (Cursor c = app.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (RuntimeException e) {
            Log.w("Kamerplan", "naam", e);
        }
        return "kamerplan.json";
    }

    @JavascriptInterface
    public void read() {
        work.execute(() -> {
            String s = prefs.getString("uri", null);
            if (s == null) {
                tell("err", null, null);
                return;
            }
            try (InputStream in = app.getContentResolver().openInputStream(Uri.parse(s))) {
                if (in == null) throw new IOException("leeg");
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] q = new byte[65536];
                for (int n; (n = in.read(q)) > 0; ) {
                    b.write(q, 0, n);
                    if (b.size() > MAX) throw new IOException("te groot");
                }
                tell("read", null, new String(b.toByteArray(), StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException e) {
                Log.e("Kamerplan", "drive lezen", e);
                tell("err", null, null);
            }
        });
    }

    @JavascriptInterface
    public void write(String text) {
        work.execute(() -> {
            String s = prefs.getString("uri", null);
            if (s == null) {
                tell("err", null, null);
                return;
            }
            ContentResolver r = app.getContentResolver();
            // "wt" maakt het bestand eerst leeg; anders blijft bij een kortere tekst de oude staart staan.
            try (OutputStream o = r.openOutputStream(Uri.parse(s), "wt")) {
                if (o == null) throw new IOException("leeg");
                o.write(text.getBytes(StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException e) {
                Log.e("Kamerplan", "drive schrijven", e);
                tell("err", null, null);
                return;
            }
            tell("written", null, null);
        });
    }

    @JavascriptInterface
    public void forget() {
        String s = prefs.getString("uri", null);
        prefs.edit().remove("uri").apply();
        if (s != null) release(s);
    }

    private void release(String s) {
        try {
            app.getContentResolver().releasePersistableUriPermission(Uri.parse(s), RW);
        } catch (RuntimeException ignored) {
        }
    }

    private void tell(String s, String n, String t) {
        try {
            app.callPage("kamerDrive", new JSONObject().put("s", s).put("n", n).put("t", t));
        } catch (JSONException e) {
            Log.e("Kamerplan", "drive", e);
        }
    }

    void close() {
        work.shutdown();
    }
}
