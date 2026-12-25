package be.kamerplan.app;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;
import android.webkit.JavascriptInterface;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Vragen aan de Claude-API. De sleutel staat versleuteld in een map die Android niet mee in een back-up neemt.
 * De pagina kan een sleutel bewaren of wissen, maar nooit teruglezen, en alleen naar de vaste adressen hieronder vragen.
 */
class Ai {
    private static final String BASE = "https://api.anthropic.com/v1/", ALIAS = "kamerplan-ai";
    private static final int MAX = 24 << 20;
    private final MainActivity app;
    private volatile HttpURLConnection busy;

    Ai(MainActivity app) {
        this.app = app;
    }

    private File file() {
        return new File(app.getNoBackupFilesDir(), "ai.key");
    }

    private static SecretKey secret(boolean make) throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.getKey(ALIAS, null) instanceof SecretKey) return (SecretKey) ks.getKey(ALIAS, null);
        if (!make) throw new GeneralSecurityException("geen sleutel");
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }

    private String key() {
        try {
            byte[] b = Files.readAllBytes(file().toPath());
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, secret(false), new GCMParameterSpec(128, b, 0, 12));
            return new String(c.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            return null;
        }
    }

    @JavascriptInterface
    public boolean hasKey() {
        return file().isFile() && key() != null;
    }

    @JavascriptInterface
    public boolean setKey(String k) {
        if (k == null || !k.matches("sk-ant-[A-Za-z0-9_-]{20,300}")) return false;
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, secret(true));
            byte[] iv = c.getIV(), x = c.doFinal(k.getBytes(StandardCharsets.UTF_8)), b = Arrays.copyOf(iv, iv.length + x.length);
            if (iv.length != 12) return false;
            System.arraycopy(x, 0, b, 12, x.length);
            Files.write(file().toPath(), b);
            return k.equals(key());
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            Log.e("Kamerplan", "sleutel bewaren: " + e.getClass().getSimpleName());
            return false;
        }
    }

    @JavascriptInterface
    public void clearKey() {
        stop();
        file().delete();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            ks.deleteEntry(ALIAS);
        } catch (GeneralSecurityException | IOException ignored) {
        }
    }

    /** Kijkt of de sleutel werkt voor dit model. Dat kost niets. */
    @JavascriptInterface
    public void test(String id, String model) {
        if (model != null && model.matches("claude-[a-z0-9-]{3,60}")) send(id, "models/" + model, null);
    }

    @JavascriptInterface
    public void ask(String id, String body) {
        send(id, "messages", body);
    }

    @JavascriptInterface
    public void stop() {
        HttpURLConnection c = busy;
        busy = null;
        if (c != null) new Thread(c::disconnect).start();
    }

    private void send(String id, String path, String body) {
        new Thread(() -> {
            int status = 0;
            String out = "";
            HttpURLConnection c = null;
            try {
                String key = key();
                if (key == null) {
                    status = 401;
                } else {
                    c = (HttpURLConnection) new URL(BASE + path).openConnection();
                    if (body != null) busy = c;
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(body == null ? 20000 : 600000);
                    c.setRequestProperty("x-api-key", key);
                    c.setRequestProperty("anthropic-version", "2023-06-01");
                    if (body != null) {
                        byte[] b = body.getBytes(StandardCharsets.UTF_8);
                        c.setRequestMethod("POST");
                        c.setDoOutput(true);
                        c.setRequestProperty("content-type", "application/json");
                        c.setFixedLengthStreamingMode(b.length);
                        try (OutputStream o = c.getOutputStream()) {
                            o.write(b);
                        }
                    }
                    int s = c.getResponseCode();
                    out = read(s < 400 ? c.getInputStream() : c.getErrorStream());
                    status = s;
                }
            } catch (IOException | RuntimeException e) {
                Log.e("Kamerplan", "Claude: " + e.getClass().getSimpleName());
            } finally {
                if (c != null) c.disconnect();
                if (busy == c) busy = null;
            }
            try {
                app.callPage("kamerAi", new JSONObject().put("id", id).put("status", status).put("body", out));
            } catch (JSONException ignored) {
            }
        }).start();
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        try (InputStream i = in) {
            for (int n; (n = i.read(b)) > 0; ) {
                o.write(b, 0, n);
                if (o.size() > MAX) throw new IOException("te groot");
            }
        }
        return o.toString("UTF-8");
    }
}
