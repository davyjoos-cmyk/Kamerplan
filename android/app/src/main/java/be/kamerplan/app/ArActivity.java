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

/** Meet met de camera: hoeken en hoogte van de kamer, daarna ramen, deuren, stopcontacten, schakelaars en meubels. */
public class ArActivity extends Activity implements GLSurfaceView.Renderer {
    static final String RESULT = "resultaat";
    private static final String TAG = "KamerAR";
    private static final int ASK_CAMERA = 7;

    private GLSurfaceView gl;
    private ArOverlay over;
    private TextView info;
    private Button put, undo, height, done;
    private final Button[] kinds = new Button[5];

    private Session session;
    private boolean askedInstall, resized = true;
    private int width = 1, heightPx = 1;
    private String lastLog = "";

    // Alles hieronder wordt alleen in de tekendraad gebruikt, behalve de vlaggen.
    private final List<Anchor> corners = new ArrayList<>();
    private Plane floor;
    private float[] aim;          // punt op de vloer onder het kruisje
    private float roomHeight = 0, liveHeight = 0;
    private volatile boolean wantPut, wantUndo, wantDone;

    private static final int CORNER = 0, HEIGHT = 1, WINDOW = 2, DOOR = 3, SOCKET = 4, SWITCH = 5, FURNITURE = 6;
    private static final String[] NAME = {"Hoek", "Hoogte", "Raam", "Deur", "Stopcontact", "Schakelaar", "Meubel"};
    private static final String[] KEY = {null, null, "win", "door", "sock", "sw", null};
    private volatile int mode = CORNER;
    private int shownMode = CORNER;

    /** Iets op een muur: muur w loopt van hoek w naar de volgende, t is de plaats langs de muur, z de hoogte. */
    private static final class OnWall {
        int kind, w;
        float t0, z0, t1, z1;
    }

    /** Een meubel: twee hoeken van de voorkant en een hoek achteraan, met de hoogte als die gemeten is. */
    private static final class Furniture {
        final List<Anchor> a = new ArrayList<>();
        float h;
    }

    private final List<Object> made = new ArrayList<>();
    private OnWall first;
    private Furniture part;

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
        LinearLayout top = new LinearLayout(this);
        for (int i = 0; i < kinds.length; i++) {
            int m = WINDOW + i;
            kinds[i] = button(i == 2 ? "Contact" : i == 3 ? "Knop" : NAME[m], 0xFFFFFFFF, v -> mode = mode == m ? CORNER : m);
            kinds[i].setContentDescription(NAME[m]);
            kinds[i].setTextSize(14);
            kinds[i].setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
            p.setMargins(dp(3), 0, dp(3), dp(8));
            top.addView(kinds[i], p);
        }
        bar.addView(top);
        put = button("Hoek zetten", 0xFFFFE600, v -> wantPut = true);
        bar.addView(put, row());
        LinearLayout second = new LinearLayout(this);
        undo = button("Terug", 0xFFFFFFFF, v -> wantUndo = true);
        height = button("Hoogte", 0xFFFFFFFF, v -> mode = mode == HEIGHT ? CORNER : HEIGHT);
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
        show("Camera starten…", 0, false, "Hoek zetten");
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

    private void show(String text, int n, boolean ready, String action) {
        if (!text.replaceAll("[0-9,]+", "#").equals(lastLog)) {
            lastLog = text.replaceAll("[0-9,]+", "#");
            Log.i(TAG, text);
        }
        int m = mode;
        boolean skip = part != null && part.a.size() == 3;
        runOnUiThread(() -> {
            info.setText(text);
            put.setText(action);
            enable(put, ready);
            enable(undo, n > 0);
            height.setText(m == HEIGHT ? "Stop" : roomHeight > 0 ? "Hoogte " + cm(roomHeight) : "Hoogte");
            enable(height, n > 2);
            done.setText(skip ? "Overslaan" : "Klaar");
            enable(done, n > 2);
            for (int i = 0; i < kinds.length; i++) {
                boolean on = m == WINDOW + i;
                kinds[i].setBackground(box(on ? 0xFFFFE600 : 0xFFFFFFFF));
                kinds[i].setSelected(on);
                enable(kinds[i], n > 2);
            }
        });
    }

    private static void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1f : .5f);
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
            over.shapes(null);
            over.set(null, null, null, false);
            show("Beweeg je telefoon rustig heen en weer. Zorg voor genoeg licht.", n, false, "Even wachten");
            return;
        }
        Pose eye = cam.getDisplayOrientedPose();
        float[] o = eye.getTranslation(), z = eye.getZAxis(), d = {-z[0], -z[1], -z[2]};
        findFloor(s, o[1]);
        if (floor == null) {
            over.shapes(null);
            over.set(null, null, null, false);
            show("Richt op de vloer en beweeg rustig, tot de app de vloer herkent.", n, false, "Even wachten");
            return;
        }
        float y = floor.getCenterPose().ty();
        aim = ArMath.floor(o, d, y);

        List<float[]> pts = new ArrayList<>();
        for (Anchor a : corners) pts.add(new float[]{a.getPose().tx(), y, a.getPose().tz()});
        if (n < 3) mode = CORNER;
        int m = mode;
        if (m != shownMode) {
            shownMode = m;
            first = null;
            drop(part);
            part = null;
            wantPut = false;
        }
        boolean press = wantPut, back = wantUndo;
        wantPut = wantUndo = false;
        if (back) {
            undoLast();
            return;
        }

        String text, action;
        boolean ready;
        float[] top = null, hit = null;
        int hitWall = -1;
        liveHeight = 0;

        if (m == HEIGHT) {
            // De straal door het kruisje, het dichtst bij een loodlijn boven een hoek.
            top = above(o, d, pts, y, 1.5f, 8);
            ready = top != null;
            text = ready ? "Hoogte: " + cm(liveHeight) + ". Richt juist op het plafond, recht boven de hoek." : "Richt op het plafond, recht boven een van je hoeken.";
            action = "Hoogte vastleggen";
            if (press && ready) {
                roomHeight = liveHeight;
                mode = CORNER;
            }
        } else if (m >= WINDOW && m <= SWITCH) {
            float lim = roomHeight > 0 ? roomHeight : 3.5f;
            for (int i = 0; i < n; i++) {
                float[] q = ArMath.wall(o, d, pts.get(i), pts.get((i + 1) % n), y, lim);
                if (q != null && (hit == null || q[0] < hit[0])) {
                    hit = q;
                    hitWall = i;
                }
            }
            boolean two = m <= DOOR;
            if (first != null && hit != null && hitWall != first.w) hit = null;
            ready = hit != null;
            String what = m == WINDOW ? "het raam" : "de deur";
            if (!ready) text = first == null ? "Richt op een muur." : "Blijf op dezelfde muur.";
            else if (!two) text = "Richt op het midden van " + (m == SOCKET ? "het stopcontact" : "de schakelaar") + ". Hoogte: " + cm(hit[2]) + ".";
            else if (first == null) text = "Richt op een hoek van " + what + ", op de rand van het kader.";
            else text = "Nu de hoek schuin ertegenover: " + cm(Math.abs(hit[1] - first.t0)) + " breed, " + cm(Math.abs(hit[2] - first.z0)) + " hoog.";
            action = !two ? NAME[m] + " zetten" : first == null ? "Eerste hoek zetten" : "Tweede hoek zetten";
            if (press && ready) {
                if (two && first == null) {
                    first = new OnWall();
                    first.kind = m;
                    first.w = hitWall;
                    first.t0 = hit[1];
                    first.z0 = hit[2];
                } else {
                    OnWall e = two ? first : new OnWall();
                    if (!two) {
                        e.kind = m;
                        e.w = hitWall;
                        e.t0 = hit[1];
                        e.z0 = hit[2];
                    }
                    e.t1 = hit[1];
                    e.z1 = hit[2];
                    if (!two || Math.abs(e.t1 - e.t0) > .1f && Math.abs(e.z1 - e.z0) > .1f) {
                        made.add(e);
                        Log.i(TAG, NAME[m] + " gezet");
                    }
                    first = null;
                }
            }
        } else if (m == FURNITURE) {
            int c = part == null ? 0 : part.a.size();
            if (c < 3) {
                ready = aim != null;
                text = c == 0 ? "Meubel: richt op de vloer bij een hoek van de voorkant."
                        : c == 1 ? "Nu de andere hoek van de voorkant" + (ready ? ": " + cm(flat(at(part.a.get(0)), aim)) + "." : ".")
                        : "Nu een hoek achteraan, waar het meubel tegen de muur staat.";
                action = "Hoek " + (c + 1) + " van 3 zetten";
                if (press && ready) {
                    if (part == null) part = new Furniture();
                    part.a.add(s.createAnchor(Pose.makeTranslation(aim)));
                }
            } else {
                List<float[]> q = new ArrayList<>();
                for (Anchor a : part.a) q.add(new float[]{at(a)[0], y, at(a)[2]});
                top = above(o, d, q, y, .05f, 4);
                ready = top != null;
                text = ready ? "Hoogte: " + cm(liveHeight) + ". Richt op de bovenkant, recht boven een hoek." : "Richt op de bovenkant van het meubel, recht boven een hoek. Of tik op Overslaan.";
                action = "Hoogte vastleggen";
                boolean skip = wantDone;
                wantDone = false;
                if (skip || press && ready) {
                    part.h = skip ? 0 : liveHeight;
                    made.add(part);
                    part = null;
                    top = null;
                    Log.i(TAG, "Meubel gezet");
                }
            }
        } else {
            boolean locked = !made.isEmpty();
            ready = aim != null && !locked;
            action = "Hoek zetten";
            if (locked) text = "Kies hierboven wat je nog wilt aanwijzen, of tik op Klaar.";
            else if (aim == null) text = "Richt het kruisje op de vloer.";
            else if (n == 0) text = "Richt op een hoek van de kamer, waar de vloer en twee muren samenkomen.";
            else {
                text = "Hoek " + (n + 1) + ": " + cm(flat(aim, pts.get(n - 1))) + " van de vorige.";
                if (n > 2) text += " Alle hoeken gezet? Doe dan de hoogte, wijs ramen en meubels aan of tik op Klaar.";
            }
            if (press && ready) {
                corners.add(s.createAnchor(Pose.makeTranslation(aim)));
                Log.i(TAG, "hoek " + corners.size());
            }
        }

        if (wantDone) {
            wantDone = false;
            if (n > 2) {
                finishWith(pts);
                return;
            }
        }
        draw(cam, pts, m == CORNER && made.isEmpty() ? aim : null, top, hit, hitWall, m == FURNITURE ? aim : null);
        show(text, n, ready, action);
    }

    private static float[] at(Anchor a) {
        return a.getPose().getTranslation();
    }

    private static float flat(float[] a, float[] b) {
        return (float) Math.hypot(a[0] - b[0], a[2] - b[2]);
    }

    /** Punt recht boven een van de hoeken waar je naar kijkt; zet ook liveHeight. */
    private float[] above(float[] o, float[] d, List<float[]> pts, float y, float min, float max) {
        float best = .35f;
        float[] top = null;
        for (float[] p : pts) {
            float[] h = ArMath.height(o, d, p, y, min, max);
            if (h != null && h[1] < best) {
                best = h[1];
                liveHeight = h[0];
                top = new float[]{p[0], y + h[0], p[2]};
            }
        }
        return top;
    }

    private static void drop(Furniture f) {
        if (f != null) for (Anchor a : f.a) a.detach();
    }

    /** Eerst het halve werk weg, dan het laatste element, dan de laatste hoek. */
    private void undoLast() {
        if (first != null) first = null;
        else if (part != null) {
            part.a.remove(part.a.size() - 1).detach();
            if (part.a.isEmpty()) part = null;
        } else if (!made.isEmpty()) {
            Object e = made.remove(made.size() - 1);
            if (e instanceof Furniture) drop((Furniture) e);
        } else if (mode != CORNER) mode = CORNER;
        else if (!corners.isEmpty()) corners.remove(corners.size() - 1).detach();
    }

    private void finishWith(List<float[]> pts) {
        try {
            JSONArray a = new JSONArray(), el = new JSONArray(), fu = new JSONArray();
            for (float[] p : pts) a.put(new JSONArray().put(p[0] * 100.0).put(p[2] * 100.0));
            for (Object x : made) {
                if (x instanceof OnWall) {
                    OnWall e = (OnWall) x;
                    el.put(new JSONObject().put("k", KEY[e.kind]).put("w", e.w)
                            .put("t0", Math.min(e.t0, e.t1) * 100.0).put("t1", Math.max(e.t0, e.t1) * 100.0)
                            .put("z0", Math.min(e.z0, e.z1) * 100.0).put("z1", Math.max(e.z0, e.z1) * 100.0));
                } else {
                    Furniture f = (Furniture) x;
                    JSONArray q = new JSONArray();
                    for (Anchor c : f.a) q.put(new JSONArray().put(at(c)[0] * 100.0).put(at(c)[2] * 100.0));
                    fu.put(new JSONObject().put("p", q).put("h", f.h * 100.0));
                }
            }
            JSONObject o = new JSONObject().put("ok", true).put("pts", a).put("el", el).put("fu", fu);
            if (roomHeight > 0) o.put("h", roomHeight * 100.0);
            Log.i(TAG, "klaar " + o);
            send(o);
        } catch (org.json.JSONException e) {
            fail("De maten konden niet bewaard worden.");
        }
    }

    private void draw(Camera cam, List<float[]> pts, float[] aim, float[] top, float[] hit, int hitWall, float[] ground) {
        float[] v = new float[16], p = new float[16], m = new float[16];
        cam.getViewMatrix(v, 0);
        cam.getProjectionMatrix(p, 0, .05f, 50);
        Matrix.multiplyMM(m, 0, p, 0, v, 0);
        List<float[]> scr = new ArrayList<>();
        for (float[] q : pts) scr.add(project(m, q));
        float y = pts.isEmpty() ? 0 : pts.get(0)[1];
        float[] base = null, high = null;
        if (top != null) {
            high = project(m, top);
            base = project(m, new float[]{top[0], y, top[2]});
        }
        List<float[][]> shapes = new ArrayList<>();
        int n = pts.size();
        if (aim == null && n > 2) shapes.add(new float[][]{scr.get(n - 1), scr.get(0)});
        for (Object x : made) {
            if (x instanceof OnWall) {
                OnWall e = (OnWall) x;
                shapes.add(box(m, pts, e.w, e.t0, e.z0, e.t1, e.z1));
            } else shapes.add(ground(m, (Furniture) x, null, y));
        }
        if (hit != null && first != null) shapes.add(box(m, pts, first.w, first.t0, first.z0, hit[1], hit[2]));
        else if (hit != null) shapes.add(box(m, pts, hitWall, hit[1], hit[2], hit[1], hit[2]));
        if (part != null) shapes.add(ground(m, part, part.a.size() < 3 ? ground : null, y));
        over.shapes(shapes);
        over.set(scr, base, high, aim != null);
    }

    private float[][] box(float[] m, List<float[]> pts, int w, float t0, float z0, float t1, float z1) {
        float[] a = pts.get(w % pts.size()), b = pts.get((w + 1) % pts.size());
        float len = Math.max(.01f, flat(a, b)), ux = (b[0] - a[0]) / len, uz = (b[2] - a[2]) / len;
        float[][] c = {{t0, z0}, {t1, z0}, {t1, z1}, {t0, z1}};
        if (Math.abs(t0 - t1) < .001f && Math.abs(z0 - z1) < .001f)
            return new float[][]{project(m, new float[]{a[0] + ux * t0, a[1] + z0, a[2] + uz * t0})};
        float[][] r = new float[4][];
        for (int i = 0; i < 4; i++) r[i] = project(m, new float[]{a[0] + ux * c[i][0], a[1] + c[i][1], a[2] + uz * c[i][0]});
        return r;
    }

    private float[][] ground(float[] m, Furniture f, float[] aim, float y) {
        List<float[]> q = new ArrayList<>();
        for (Anchor a : f.a) q.add(project(m, new float[]{at(a)[0], y, at(a)[2]}));
        if (aim != null) q.add(project(m, aim));
        return q.toArray(new float[0][]);
    }

    private float[] project(float[] m, float[] q) {
        float[] r = new float[4];
        Matrix.multiplyMV(r, 0, m, 0, new float[]{q[0], q[1], q[2], 1}, 0);
        if (r[3] < .02f) return null;
        return new float[]{(r[0] / r[3] + 1) / 2 * width, (1 - r[1] / r[3]) / 2 * heightPx};
    }
}
