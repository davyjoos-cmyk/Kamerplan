package be.kamerplan.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.List;

/** Kruisje, gezette hoeken en lijnen over het camerabeeld. */
class ArOverlay extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), dark = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private volatile List<float[]> pts;
    private volatile float[] base, high;
    private volatile boolean aim;
    private volatile List<float[][]> shapes;

    ArOverlay(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        line.setColor(0xFFFFE600);
        line.setStrokeWidth(3 * d);
        dark.setColor(0xFF141413);
        dark.setStrokeWidth(6 * d);
        text.setColor(0xFF141413);
        text.setTextSize(14 * d);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
    }

    /** Vormen op de muren en meubels: elk een rij schermpunten, de laatste sluit aan op de eerste. */
    void shapes(List<float[][]> s) {
        shapes = s;
    }

    void set(List<float[]> pts, float[] base, float[] high, boolean aim) {
        this.pts = pts;
        this.base = base;
        this.high = high;
        this.aim = aim;
        postInvalidate();
    }

    private void line(Canvas c, float[] a, float[] b) {
        if (a == null || b == null) return;
        c.drawLine(a[0], a[1], b[0], b[1], dark);
        c.drawLine(a[0], a[1], b[0], b[1], line);
    }

    @Override
    protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f, r = 16 * d;
        List<float[][]> v = shapes;
        if (v != null) for (float[][] q : v)
            if (q.length == 1) {
                if (q[0] != null) {
                    c.drawCircle(q[0][0], q[0][1], 9 * d, dark);
                    c.drawCircle(q[0][0], q[0][1], 6 * d, line);
                }
            } else for (int i = 0; i < q.length; i++) line(c, q[i], q[(i + 1) % q.length]);
        List<float[]> p = pts;
        if (p != null) {
            for (int i = 0; i + 1 < p.size(); i++) line(c, p.get(i), p.get(i + 1));
            if (!p.isEmpty() && aim) line(c, p.get(p.size() - 1), new float[]{x, y});
            line(c, base, high);
            for (int i = 0; i < p.size(); i++) {
                float[] q = p.get(i);
                if (q == null) continue;
                c.drawCircle(q[0], q[1], 14 * d, dark);
                c.drawCircle(q[0], q[1], 12 * d, line);
                c.drawText(String.valueOf(i + 1), q[0], q[1] + 5 * d, text);
            }
        }
        for (Paint k : new Paint[]{dark, line}) {
            c.drawLine(x - r, y, x + r, y, k);
            c.drawLine(x, y - r, x, y + r, k);
        }
    }
}
