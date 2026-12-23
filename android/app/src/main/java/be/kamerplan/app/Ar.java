package be.kamerplan.app;

import android.content.Context;
import android.content.Intent;
import android.util.Base64;
import android.webkit.JavascriptInterface;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/** Start het meten met de camera vanuit de pagina. */
class Ar {
    static final int ASK = 41;
    private final MainActivity app;

    Ar(MainActivity app) {
        this.app = app;
    }

    @JavascriptInterface
    public void start() {
        open(false);
    }

    /** Proefmeting: alleen de afstand tussen twee punten op de vloer. */
    @JavascriptInterface
    public void test() {
        open(true);
    }

    /** Foto van een gemeten muur als base64, of leeg. */
    @JavascriptInterface
    public String photo(int wall) {
        File f = new File(dir(app), wall + ".jpg");
        if (wall < 0 || !f.isFile() || f.length() > 8_000_000) return "";
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (IOException e) {
            return "";
        }
    }

    static File dir(Context c) {
        return new File(c.getCacheDir(), "ar");
    }

    @SuppressWarnings("deprecation")
    private void open(boolean test) {
        app.runOnUiThread(() -> app.startActivityForResult(new Intent(app, ArActivity.class).putExtra(ArActivity.TEST_ONLY, test), ASK));
    }
}
