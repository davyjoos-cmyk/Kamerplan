package be.kamerplan.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import java.io.File;

/** Toont de Kamerplan-pagina uit de app zelf. Er is geen internet nodig. */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String START = "https://" + HOST + "/assets/www/index.html";
    private static final int ASK_FILE = 1, ASK_PHOTO = 2, ASK_CAMERA = 3, ASK_LIVE = 4;

    private WebView web;
    private ValueCallback<Uri[]> fileResult;
    private Drive drive;
    private String shared;
    private Uri photo;
    private PermissionRequest live;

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
        s.setMediaPlaybackRequiresUserGesture(false);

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

            /** Alleen de eigen pagina krijgt de camera, en alleen beeld, geen geluid. */
            @Override
            public void onPermissionRequest(PermissionRequest q) {
                String[] want = q.getResources();
                if (!HOST.equals(q.getOrigin().getHost()) || want.length != 1 || !PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(want[0])) {
                    q.deny();
                } else if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    q.grant(want);
                } else {
                    if (live != null) live.deny();
                    live = q;
                    requestPermissions(new String[]{Manifest.permission.CAMERA}, ASK_LIVE);
                }
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest q) {
                if (q == live) live = null;
            }
        });
        web.addJavascriptInterface(new Files(this), "KamerAndroid");
        web.addJavascriptInterface(new Updater(this), "KamerUpdater");
        drive = new Drive(this);
        web.addJavascriptInterface(drive, "KamerDrive");
        web.addJavascriptInterface(new Ar(this), "KamerAr");
        web.addJavascriptInterface(new Ai(this), "KamerAi");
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
        if (pics && p.isCaptureEnabled()) {
            // De app vraagt de camera ook voor het meten, dus Android wil hier eerst toestemming.
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) takePhoto();
            else requestPermissions(new String[]{Manifest.permission.CAMERA}, ASK_CAMERA);
            return true;
        }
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

    /** Opent de camera-app; de foto komt tijdelijk in de cache en gaat weg bij de volgende. */
    private void takePhoto() {
        try {
            File dir = new File(getCacheDir(), "photos");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("map");
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) f.delete();
            photo = FileProvider.getUriForFile(this, getPackageName() + ".files", new File(dir, System.currentTimeMillis() + ".jpg"));
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, photo)
                    .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri("", photo));
            startActivityForResult(i, ASK_PHOTO);
        } catch (RuntimeException e) {
            Log.e("Kamerplan", "camera", e);
            noPhoto("De camera kon niet openen. Kies een bestaande foto.");
        }
    }

    private void noPhoto(String why) {
        photo = null;
        if (fileResult != null) fileResult.onReceiveValue(null);
        fileResult = null;
        if (why != null) Toast.makeText(this, why, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] r) {
        super.onRequestPermissionsResult(code, names, r);
        boolean yes = r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED;
        if (code == ASK_LIVE) {
            if (live != null) {
                if (yes) live.grant(live.getResources());
                else live.deny();
            }
            live = null;
            return;
        }
        if (code != ASK_CAMERA) return;
        if (yes) takePhoto();
        else noPhoto("Zonder toestemming voor de camera kun je een bestaande foto kiezen.");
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
        if (code == ASK_PHOTO) {
            if (result != RESULT_OK || photo == null || fileResult == null) {
                noPhoto(null);
                return;
            }
            fileResult.onReceiveValue(new Uri[]{photo});
            fileResult = null;
            photo = null;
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
