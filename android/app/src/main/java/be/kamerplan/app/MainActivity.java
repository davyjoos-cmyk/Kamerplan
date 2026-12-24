package be.kamerplan.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

/** Toont de Kamerplan-pagina uit de app zelf. Er is geen internet nodig. */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String START = "https://" + HOST + "/assets/www/index.html";
    private static final int ASK_FILE = 1;

    private WebView web;
    private ValueCallback<Uri[]> fileResult;
    private Drive drive;
    private String shared;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);

        web = new WebView(this);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setBackgroundColor(getColor(R.color.vlak));
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setTextZoom(100);

        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (HOST.equals(r.getUrl().getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                } catch (ActivityNotFoundException ignored) {
                }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                return chooseFile(cb, p);
            }
        });
        web.addJavascriptInterface(new Files(this), "KamerAndroid");
        web.addJavascriptInterface(new Updater(this), "KamerUpdater");
        drive = new Drive(this);
        web.addJavascriptInterface(drive, "KamerDrive");
        web.addJavascriptInterface(new Ar(this), "KamerAr");
        // Na draaien of vanuit recente apps komt dezelfde tekst niet opnieuw binnen.
        if (state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) receive(getIntent());
        web.loadUrl(START);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (receive(i)) web.evaluateJavascript("window.kamerTekst&&kamerTekst()", null);
    }

    /** Bewaart gedeelde tekst tot de pagina ze ophaalt. De pagina toont eerst wat ze ermee zou doen. */
    private synchronized boolean receive(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return false;
        CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (t == null || t.length() == 0 || t.length() > 200000) return false;
        shared = t.toString();
        return true;
    }

    synchronized String takeShared() {
        String t = shared;
        shared = null;
        return t == null ? "" : t;
    }

    /** Stuurt een bericht van de updater naar de pagina. */
    void tellPage(org.json.JSONObject o) {
        callPage("kamerUpdate", o);
    }

    /** Roept een functie van de pagina aan met een object als bericht. */
    void callPage(String fn, org.json.JSONObject o) {
        String js = o.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        runOnUiThread(() -> web.evaluateJavascript("window." + fn + "&&" + fn + "(" + js + ")", null));
    }

    private boolean chooseFile(ValueCallback<Uri[]> cb, WebChromeClient.FileChooserParams p) {
        if (fileResult != null) fileResult.onReceiveValue(null);
        fileResult = cb;
        // Back-ups zijn json: niet elke bestandsapp herkent dat type, dus dan alles tonen.
        String[] want = p.getAcceptTypes();
        boolean pics = want != null && want.length == 1 && want[0].startsWith("image/");
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(pics ? "image/*" : "*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE);
        try {
            startActivityForResult(i, ASK_FILE);
            return true;
        } catch (ActivityNotFoundException e) {
            fileResult = null;
            return false;
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == Drive.CREATE || code == Drive.OPEN) {
            drive.picked(code, result == RESULT_OK && data != null ? data.getData() : null);
            return;
        }
        if (code == Ar.ASK) {
            String r = data != null ? data.getStringExtra(ArActivity.RESULT) : null;
            if (r != null) try {
                callPage("kamerAr", new org.json.JSONObject(r));
            } catch (org.json.JSONException ignored) {
            }
            return;
        }
        if (code != ASK_FILE || fileResult == null) return;
        Uri[] picked = null;
        if (result == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                picked = new Uri[data.getClipData().getItemCount()];
                for (int k = 0; k < picked.length; k++) picked[k] = data.getClipData().getItemAt(k).getUri();
            } else if (data.getData() != null) {
                picked = new Uri[]{data.getData()};
            }
        }
        fileResult.onReceiveValue(picked);
        fileResult = null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("!!(window.kamerBack&&kamerBack())", done -> {
            if (!"true".equals(done)) moveTaskToBack(true);
        });
    }

    @Override
    protected void onDestroy() {
        drive.close();
        web.destroy();
        super.onDestroy();
    }
}
