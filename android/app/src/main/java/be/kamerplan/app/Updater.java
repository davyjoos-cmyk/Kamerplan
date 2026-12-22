package be.kamerplan.app;

import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.provider.Settings;
import android.util.Log;
import android.webkit.JavascriptInterface;

import androidx.core.content.FileProvider;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Kijkt op GitHub of er een nieuwere versie is, haalt die op en opent het installatiescherm van Android. */
class Updater {
    private static final String BASE = "https://github.com/" + BuildConfig.REPO + "/releases/";
    private final MainActivity app;
    private int current = BuildConfig.VERSION_CODE, latest;
    private boolean busy;

    Updater(MainActivity app) {
        this.app = app;
    }

    private void tell(String state, Object value) {
        try {
            app.tellPage(new JSONObject().put("s", state).put("v", value));
        } catch (JSONException ignored) {
        }
    }

    private synchronized boolean claim() {
        if (busy) return false;
        busy = true;
        return true;
    }

    private void run(Task t) {
        if (!claim()) return;
        new Thread(() -> {
            try {
                t.run();
            } catch (Exception e) {
                Log.e("Kamerplan", "update", e);
                tell("err", "");
            } finally {
                busy = false;
            }
        }).start();
    }

    private interface Task {
        void run() throws Exception;
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        return c;
    }

    @JavascriptInterface
    public String version() {
        return BuildConfig.VERSION_NAME;
    }

    /** Alleen in de testversie: doe alsof deze versie ouder is. */
    @JavascriptInterface
    public void pretend(int code) {
        if (BuildConfig.DEBUG) current = code;
    }

    @JavascriptInterface
    public void check() {
        run(() -> {
            // github.com/.../releases/latest stuurt door naar .../releases/tag/v1.0.N
            String url = BASE + "latest";
            int found = 0;
            for (int hop = 0; hop < 5 && found == 0; hop++) {
                HttpURLConnection c = open(url);
                c.setInstanceFollowRedirects(false);
                String to = c.getHeaderField("Location");
                c.disconnect();
                if (to == null || !to.startsWith("https://github.com/")) break;
                Matcher m = Pattern.compile("/releases/tag/v1\\.0\\.(\\d{1,7})$").matcher(to);
                if (m.find()) found = Integer.parseInt(m.group(1));
                url = to;
            }
            if (found == 0) throw new IOException("geen versie gevonden");
            latest = found;
            tell(found > current ? "new" : "none", "1.0." + found);
        });
    }

    @JavascriptInterface
    public void install() {
        run(() -> {
            if (latest <= current) return;
            File dir = new File(app.getCacheDir(), "updates"), apk = new File(dir, "kamerplan-" + latest + ".apk");
            if (!valid(apk)) {
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("map");
                download(BASE + "download/v1.0." + latest + "/kamerplan.apk", apk);
                if (!valid(apk)) {
                    apk.delete();
                    throw new IOException("bestand klopt niet");
                }
            }
            if (!app.getPackageManager().canRequestPackageInstalls()) {
                tell("perm", "");
                app.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.getPackageName())));
                return;
            }
            Uri u = FileProvider.getUriForFile(app, app.getPackageName() + ".files", apk);
            app.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
            tell("ready", "1.0." + latest);
        });
    }

    /** Android controleert bij het installeren ook nog of de sleutel dezelfde is. */
    private boolean valid(File apk) {
        if (!apk.isFile()) return false;
        PackageInfo p = app.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
        return p != null && app.getPackageName().equals(p.packageName) && p.versionCode == latest;
    }

    private void download(String url, File to) throws IOException {
        HttpURLConnection c = open(url);
        try {
            if (c.getResponseCode() != 200) throw new IOException("status " + c.getResponseCode());
            long total = c.getContentLengthLong(), done = 0;
            int shown = -1;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(to)) {
                byte[] b = new byte[32768];
                for (int n; (n = in.read(b)) > 0; ) {
                    out.write(b, 0, n);
                    done += n;
                    int p = total > 0 ? (int) (done * 100 / total) : 0;
                    if (p != shown) tell("load", shown = p);
                }
            }
            if (total > 0 && done != total) throw new IOException("onvolledig");
        } finally {
            c.disconnect();
        }
    }
}
