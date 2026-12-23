package be.kamerplan.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.ar.core.Anchor;
import com.google.ar.core.ArCoreApk;
import com.google.ar.core.Camera;
import com.google.ar.core.Config;
import com.google.ar.core.Coordinates2d;
import com.google.ar.core.Frame;
import com.google.ar.core.Plane;
import com.google.ar.core.Pose;
import com.google.ar.core.Session;
import com.google.ar.core.TrackingState;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Meet de hoeken van een kamer met de camera: richt op een hoek van de vloer en zet een punt. */
public class ArActivity extends Activity implements GLSurfaceView.Renderer {
    static final String RESULT = "resultaat";
    private static final String TAG = "KamerAR";
    private static final int ASK_CAMERA = 7;

    private GLSurfaceView gl;
    private ArOverlay over;
    private TextView info;
    private Button put, undo, height, done;

    private Session session;
    private boolean askedInstall, resized = true;
    private int width = 1, heightPx = 1;
    private String lastLog = "";

    // Alles hieronder wordt alleen in de tekendraad gebruikt, behalve de vlaggen.
    private final List<Anchor> corners = new ArrayList<>();
    private Plane floor;
    private float[] aim;          // punt op de vloer onder het kruisje
    private float roomHeight = 0, liveHeight = 0;
    private volatile boolean wantPut, wantUndo, wantHeight, heightMode, wantDone;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        gl = new GLSurfaceView(this);
        gl.setPreserveEGLContextOnPause(true);
        gl.setEGLContextClientVersion(2);
        gl.setRenderer(this);
        root.addView(gl);
        over = new ArOverlay(this);
        root.addView(over);

        info = new TextView(this);
        info.setTextColor(Color.WHITE);
        info.setTextSize(17);
        info.setPadding(dp(16), dp(12), dp(16), dp(12));
        info.setBackground(box(0xCC141413));
        info.setText("Camera starten…");
        FrameLayout.LayoutParams t = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        t.setMargins(dp(12), dp(40), dp(12), 0);
        root.addView(info, t);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        put = button("Hoek zetten", 0xFFFFE600, v -> {
            if (heightMode) wantHeight = true; else wantPut = true;
        });
        bar.addView(put, row());
        LinearLayout second = new LinearLayout(this);
        undo = button("Terug", 0xFFFFFFFF, v -> wantUndo = true);
        height = button("Hoogte", 0xFFFFFFFF, v -> heightMode = !heightMode);
        done = button("Klaar", 0xFFFFFFFF, v -> wantDone = true);
        for (Button b : new Button[]{undo, height, done}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(52), 1);
            p.setMargins(dp(4), dp(8), dp(4), 0);
            second.addView(b, p);
        }
        bar.addView(second);
        FrameLayout.LayoutParams b = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        b.setMargins(dp(12), 0, dp(12), dp(32));
        root.addView(bar, b);
        setContentView(root);
        show("Camera starten…", 0, false);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable box(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(8));
        return d;
    }

    private Button button(String text, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setTextColor(0xFF141413);
        b.setBackground(box(color));
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams row() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(56));
        p.setMargins(dp(4), 0, dp(4), 0);
        return p;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            if (!asked) {
                asked = true;
                requestPermissions(new String[]{Manifest.permission.CAMERA}, ASK_CAMERA);
            }
            return;
        }
        try {
            if (session == null) {
                ArCoreApk.InstallStatus s = ArCoreApk.getInstance().requestInstall(this, !askedInstall);
                if (s == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    askedInstall = true;
                    return;
                }
                session = new Session(this);
                Config c = new Config(session);
                c.setPlaneFindingMode(Config.PlaneFindingMode.HORIZONTAL);
                c.setFocusMode(Config.FocusMode.AUTO);
                c.setUpdateMode(Config.UpdateMode.LATEST_CAMERA_IMAGE);
                session.configure(c);
            }
            session.resume();
            gl.onResume();
            resized = true;
        } catch (Throwable e) {
            Log.w(TAG, "start: " + e);
            fail("Je telefoon ondersteunt dit niet, of Google Play-services voor AR ontbreekt. Gebruik een foto of een rolmeter.");
        }
    }

    private boolean asked;

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code == ASK_CAMERA && (r.length == 0 || r[0] != PackageManager.PERMISSION_GRANTED))
            fail("Zonder toegang tot de camera kan de app niet meten.");
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (session != null) {
            gl.onPause();
            session.pause();
        }
    }

    @Override
    protected void onDestroy() {
        if (session != null) session.close();
        session = null;
        super.onDestroy();
    }

    private void fail(String why) {
        try {
            send(new JSONObject().put("fout", why));
        } catch (org.json.JSONException ignored) {
        }
    }

    private void send(JSONObject o) {
        runOnUiThread(() -> {
            setResult(RESULT_OK, new Intent().putExtra(RESULT, o.toString()));
            finish();
        });
    }

    private void show(String text, int n, boolean ready) {
        if (!text.replaceAll("[0-9,]+", "#").equals(lastLog)) {
            lastLog = text.replaceAll("[0-9,]+", "#");
            Log.i(TAG, text);
        }
        boolean h = heightMode;
        runOnUiThread(() -> {
            info.setText(text);
            put.setText(h ? "Hoogte vastleggen" : "Hoek zetten");
            put.setEnabled(ready);
            put.setAlpha(ready ? 1f : .5f);
            undo.setEnabled(n > 0);
            undo.setAlpha(n > 0 ? 1f : .5f);
            height.setText(h ? "Weer hoeken" : roomHeight > 0 ? "Hoogte " + cm(roomHeight) : "Hoogte");
            height.setEnabled(n > 2);
            height.setAlpha(n > 2 ? 1f : .5f);
            done.setEnabled(n > 2);
            done.setAlpha(n > 2 ? 1f : .5f);
        });
    }

    private static String cm(float m) {
        return Math.round(m * 100) + " cm";
    }

    // ---- tekenen ----

    private int program, texture, aPos, aTex;
    private final FloatBuffer ndc = floats(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}), uv = floats(new float[8]);

    private static FloatBuffer floats(float[] v) {
        FloatBuffer b = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(v).position(0);
        return b;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        return s;
    }

    @Override
    public void onSurfaceCreated(GL10 g, EGLConfig c) {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        texture = t[0];
        int target = GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
        GLES20.glBindTexture(target, texture);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER,
                "attribute vec4 p;attribute vec2 t;varying vec2 v;void main(){gl_Position=p;v=t;}"));
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER,
                "#extension GL_OES_EGL_image_external : require\nprecision mediump float;varying vec2 v;"
                        + "uniform samplerExternalOES s;void main(){gl_FragColor=texture2D(s,v);}"));
        GLES20.glLinkProgram(program);
        aPos = GLES20.glGetAttribLocation(program, "p");
        aTex = GLES20.glGetAttribLocation(program, "t");
    }

    @Override
    public void onSurfaceChanged(GL10 g, int w, int h) {
        GLES20.glViewport(0, 0, w, h);
        width = w;
        heightPx = h;
        resized = true;
    }

    @Override
    public void onDrawFrame(GL10 g) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        Session s = session;
        if (s == null) return;
        try {
            if (resized) {
                resized = false;
                s.setDisplayGeometry(getWindowManager().getDefaultDisplay().getRotation(), width, heightPx);
            }
            s.setCameraTextureName(texture);
            Frame f = s.update();
            background(f);
            measure(s, f);
        } catch (Throwable e) {
            Log.w(TAG, "beeld: " + e);
        }
    }

    private void background(Frame f) {
        if (f.getTimestamp() == 0) return;
        f.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, ndc, Coordinates2d.TEXTURE_NORMALIZED, uv);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glUseProgram(program);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, ndc);
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, uv);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aTex);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    // ---- meten ----

    /** De vloer is het laagste grote vlak dat naar boven wijst. */
    private void findFloor(Session s, float camY) {
        if (floor != null) {
            while (floor.getSubsumedBy() != null) floor = floor.getSubsumedBy();
            if (floor.getTrackingState() == TrackingState.STOPPED) floor = null;
        }
        if (!corners.isEmpty() && floor != null) return;
        for (Plane p : s.getAllTrackables(Plane.class)) {
            if (p.getTrackingState() != TrackingState.TRACKING || p.getSubsumedBy() != null) continue;
            if (p.getType() != Plane.Type.HORIZONTAL_UPWARD_FACING || p.getExtentX() * p.getExtentZ() < .15f) continue;
            float y = p.getCenterPose().ty();
            if (camY - y < .4f) continue;
            if (floor == null || y < floor.getCenterPose().ty() - .03f) floor = p;
        }
    }

    private void measure(Session s, Frame f) {
        Camera cam = f.getCamera();
        int n = corners.size();
        if (cam.getTrackingState() != TrackingState.TRACKING) {
            over.set(null, null, null, false);
            show("Beweeg je telefoon rustig heen en weer. Zorg voor genoeg licht.", n, false);
            return;
        }
        Pose eye = cam.getDisplayOrientedPose();
        float[] o = eye.getTranslation(), z = eye.getZAxis(), d = {-z[0], -z[1], -z[2]};
        findFloor(s, o[1]);
        if (floor == null) {
            over.set(null, null, null, false);
            show("Richt op de vloer en beweeg rustig, tot de app de vloer herkent.", n, false);
            return;
        }
        float y = floor.getCenterPose().ty();
        float k = d[1] < -.02f ? (y - o[1]) / d[1] : -1;
        aim = k > .3f && k < 15 ? new float[]{o[0] + d[0] * k, y, o[2] + d[2] * k} : null;

        if (wantUndo) {
            wantUndo = false;
            heightMode = false;
            if (!corners.isEmpty()) corners.remove(corners.size() - 1).detach();
        }
        if (wantPut) {
            wantPut = false;
            if (aim != null) {
                corners.add(s.createAnchor(Pose.makeTranslation(aim)));
                Log.i(TAG, "hoek " + corners.size());
            }
        }
        List<float[]> pts = new ArrayList<>();
        for (Anchor a : corners) pts.add(new float[]{a.getPose().tx(), y, a.getPose().tz()});
        n = pts.size();
        if (n < 3) heightMode = false;

        float[] top = null;
        liveHeight = 0;
        if (heightMode) {
            // De straal door het kruisje, het dichtst bij een loodlijn boven een hoek.
            float best = .35f;
            for (float[] p : pts) {
                float len = d[0] * d[0] + d[2] * d[2];
                if (len < 1e-4f) continue;
                float q = ((p[0] - o[0]) * d[0] + (p[2] - o[2]) * d[2]) / len;
                if (q <= 0) continue;
                float miss = (float) Math.hypot(o[0] + d[0] * q - p[0], o[2] + d[2] * q - p[2]), h = o[1] + d[1] * q - y;
                if (miss < best && h > 1.5f && h < 8) {
                    best = miss;
                    liveHeight = h;
                    top = new float[]{p[0], y + h, p[2]};
                }
            }
            if (wantHeight) {
                wantHeight = false;
                if (top != null) {
                    roomHeight = liveHeight;
                    heightMode = false;
                }
            }
        }
        if (wantDone) {
            wantDone = false;
            if (n > 2) {
                finishWith(pts);
                return;
            }
        }
        draw(cam, pts, heightMode ? null : aim, top);

        if (heightMode)
            show(top != null ? "Hoogte: " + cm(liveHeight) + ". Richt juist op het plafond, recht boven de hoek." : "Richt op het plafond, recht boven een van je hoeken.", n, top != null);
        else if (aim == null) show("Richt het kruisje op de vloer.", n, false);
        else if (n == 0) show("Richt op een hoek van de kamer, waar de vloer en twee muren samenkomen.", 0, true);
        else {
            float[] p = pts.get(n - 1);
            String t = "Hoek " + (n + 1) + ": " + cm((float) Math.hypot(aim[0] - p[0], aim[2] - p[2])) + " van de vorige.";
            show(n > 2 ? t + " Alle hoeken gezet? Tik op Hoogte of Klaar." : t, n, true);
        }
    }

    private void finishWith(List<float[]> pts) {
        try {
            JSONArray a = new JSONArray();
            for (float[] p : pts) a.put(new JSONArray().put(p[0] * 100.0).put(p[2] * 100.0));
            JSONObject o = new JSONObject().put("ok", true).put("pts", a);
            if (roomHeight > 0) o.put("h", roomHeight * 100.0);
            Log.i(TAG, "klaar " + o);
            send(o);
        } catch (org.json.JSONException e) {
            fail("De maten konden niet bewaard worden.");
        }
    }

    private void draw(Camera cam, List<float[]> pts, float[] aim, float[] top) {
        float[] v = new float[16], p = new float[16], m = new float[16];
        cam.getViewMatrix(v, 0);
        cam.getProjectionMatrix(p, 0, .05f, 50);
        Matrix.multiplyMM(m, 0, p, 0, v, 0);
        List<float[]> scr = new ArrayList<>();
        for (float[] q : pts) scr.add(project(m, q));
        float[] base = null, high = null;
        if (top != null) {
            high = project(m, top);
            base = project(m, new float[]{top[0], pts.get(0)[1], top[2]});
        }
        over.set(scr, base, high, aim != null);
    }

    private float[] project(float[] m, float[] q) {
        float[] r = new float[4];
        Matrix.multiplyMV(r, 0, m, 0, new float[]{q[0], q[1], q[2], 1}, 0);
        if (r[3] < .02f) return null;
        return new float[]{(r[0] / r[3] + 1) / 2 * width, (1 - r[1] / r[3]) / 2 * heightPx};
    }
}
