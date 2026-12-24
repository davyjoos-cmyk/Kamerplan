package be.kamerplan.app;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Log;
import android.webkit.JavascriptInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Bewaart bestanden uit de pagina in Download/Kamerplan en kan het laatste delen. */
class Files {
    private static final String DIR = "Kamerplan";
    private final MainActivity app;
    private OutputStream out;
    private Uri uri, last;
    private File file;
    private String type, lastType;
    private boolean auto;

    Files(MainActivity app) {
        this.app = app;
    }

    private static String mime(String n) {
        n = n.toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg")) return "image/jpeg";
        if (n.endsWith(".json")) return "application/json";
        if (n.endsWith(".pdf")) return "application/pdf";
        if (n.endsWith(".csv")) return "text/csv";
        if (n.endsWith(".html")) return "text/html";
        if (n.endsWith(".glb")) return "model/gltf-binary";
        return "application/octet-stream";
    }

    /** Automatische back-up: vervangt de vorige versie met dezelfde naam en vraagt nooit iets. */
    @JavascriptInterface
    public synchronized boolean beginAuto(String name) {
        if (Build.VERSION.SDK_INT < 29 || out != null) return false;
        name = name.replaceAll("[^A-Za-z0-9 ._()-]", "_");
        try {
            app.getContentResolver().delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                    new String[]{name, Environment.DIRECTORY_DOWNLOADS + "/" + DIR + "/"});
        } catch (RuntimeException e) {
            Log.e("Kamerplan", "vorige back-up", e);
        }
        boolean ok = begin(name);
        auto = ok;
        return ok;
    }

    @JavascriptInterface
    public synchronized boolean begin(String name) {
        abort();
        auto = false;
        name = name.replaceAll("[^A-Za-z0-9 ._()-]", "_");
        type = mime(name);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, type);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DIR);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                ContentResolver r = app.getContentResolver();
                uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return false;
                out = r.openOutputStream(uri);
            } else {
                if (app.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    app.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 3);
                    return false;
                }
                File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), DIR);
                if (!d.isDirectory() && !d.mkdirs()) return false;
                file = new File(d, name);
                out = new FileOutputStream(file);
            }
            return out != null;
        } catch (IOException | RuntimeException e) {
            Log.e("Kamerplan", "begin", e);
            abort();
            return false;
        }
    }

    @JavascriptInterface
    public synchronized boolean chunk(String base64) {
        try {
            if (out == null) return false;
            out.write(Base64.decode(base64, Base64.DEFAULT));
            return true;
        } catch (IOException | RuntimeException e) {
            Log.e("Kamerplan", "chunk", e);
            return false;
        }
    }

    @JavascriptInterface
    public synchronized boolean finish() {
        if (out == null) return false;
        try {
            out.close();
            out = null;
            if (uri != null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                app.getContentResolver().update(uri, v, null, null);
                if (!auto) {
                    last = uri;
                    lastType = type;
                }
            } else {
                final String t = type;
                MediaScannerConnection.scanFile(app, new String[]{file.getPath()}, new String[]{t}, (p, u) -> {
                    synchronized (Files.this) {
                        last = u;
                        lastType = t;
                    }
                });
            }
            uri = null;
            file = null;
            return true;
        } catch (IOException | RuntimeException e) {
            Log.e("Kamerplan", "finish", e);
            abort();
            return false;
        }
    }

    @JavascriptInterface
    public synchronized void abort() {
        try {
            if (out != null) out.close();
        } catch (IOException ignored) {
        }
        out = null;
        if (uri != null) app.getContentResolver().delete(uri, null, null);
        if (file != null) file.delete();
        uri = null;
        file = null;
    }

    /** Deelt het laatste bestand met een tekst erbij. Niet elke app neemt die tekst over, dus hij komt ook op het klembord. */
    @JavascriptInterface
    public void shareText(String text) {
        app.runOnUiThread(() -> {
            ClipboardManager c = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
            if (c != null) c.setPrimaryClip(ClipData.newPlainText("Kamerplan", text));
        });
        send(text);
    }

    /** Alleen tekst delen, bijvoorbeeld de opdracht om foto's te lezen. */
    @JavascriptInterface
    public void sendText(String text) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        app.runOnUiThread(() -> app.startActivity(Intent.createChooser(i, "Stuur naar")));
    }

    /** Tekst die een andere app met Kamerplan deelde; één keer op te halen. */
    @JavascriptInterface
    public String takeText() {
        return app.takeShared();
    }

    /** Tekst op het klembord, alleen gelezen na een tik op de plakknop. */
    @JavascriptInterface
    public String paste() {
        try {
            android.content.ClipboardManager c = (android.content.ClipboardManager) app.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            android.content.ClipData d = c == null ? null : c.getPrimaryClip();
            CharSequence t = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).coerceToText(app);
            return t == null ? "" : t.toString();
        } catch (RuntimeException e) {
            Log.e("Kamerplan", "klembord", e);
            return "";
        }
    }

    @JavascriptInterface
    public void share() {
        send(null);
    }

    private synchronized void send(String text) {
        if (last == null) return;
        Intent i = new Intent(Intent.ACTION_SEND).setType(lastType).putExtra(Intent.EXTRA_STREAM, last)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("", last));
        if (text != null) i.putExtra(Intent.EXTRA_TEXT, text);
        app.runOnUiThread(() -> app.startActivity(Intent.createChooser(i, "Deel bestand")));
    }
}
