package be.kamerplan.app;

import android.content.Intent;
import android.webkit.JavascriptInterface;

/** Start het meten met de camera vanuit de pagina. */
class Ar {
    static final int ASK = 41;
    private final MainActivity app;

    Ar(MainActivity app) {
        this.app = app;
    }

    @JavascriptInterface
    @SuppressWarnings("deprecation")
    public void start() {
        app.runOnUiThread(() -> app.startActivityForResult(new Intent(app, ArActivity.class), ASK));
    }
}
