package be.kamerplan.app;

import java.util.List;

/** Meetkunde voor het meten met de camera. Eenheid: meter, y wijst omhoog. */
final class ArMath {
    private ArMath() {
    }

    /** Waar raakt de straal uit o in richting d de vloer op hoogte y? Null als dat te ver of achter je is. */
    static float[] floor(float[] o, float[] d, float y) {
        float k = d[1] < -.02f ? (y - o[1]) / d[1] : -1;
        return k > .3f && k < 15 ? new float[]{o[0] + d[0] * k, y, o[2] + d[2] * k} : null;
    }

    /** Hoogte boven de vloer waar de straal het dichtst langs de loodlijn boven punt p komt: {hoogte, afstand ernaast}. */
    static float[] height(float[] o, float[] d, float[] p, float y, float min, float max) {
        float len = d[0] * d[0] + d[2] * d[2];
        if (len < 1e-4f) return null;
        float q = ((p[0] - o[0]) * d[0] + (p[2] - o[2]) * d[2]) / len;
        if (q <= 0) return null;
        float miss = (float) Math.hypot(o[0] + d[0] * q - p[0], o[2] + d[2] * q - p[2]), h = o[1] + d[1] * q - y;
        return h > min && h < max ? new float[]{h, miss} : null;
    }

    /**
     * Waar raakt de straal de muur van a naar b? {afstand, plaats vanaf a, hoogte boven de vloer},
     * of null als hij ernaast, erachter of te hoog uitkomt. Een kleine misser aan de rand telt mee.
     */
    static float[] wall(float[] o, float[] d, float[] a, float[] b, float y, float top) {
        float ux = b[0] - a[0], uz = b[2] - a[2], len = (float) Math.hypot(ux, uz);
        if (len < .05f) return null;
        ux /= len;
        uz /= len;
        float den = d[0] * uz - d[2] * ux;
        if (Math.abs(den) < .03f) return null;
        float k = ((a[0] - o[0]) * uz - (a[2] - o[2]) * ux) / den;
        if (k < .2f || k > 20) return null;
        float t = (o[0] + d[0] * k - a[0]) * ux + (o[2] + d[2] * k - a[2]) * uz, h = o[1] + d[1] * k - y;
        if (t < -.08f || t > len + .08f || h < -.12f || h > top + .12f) return null;
        return new float[]{k, Math.max(0, Math.min(len, t)), Math.max(0, Math.min(top, h))};
    }

    /** 1 als de hoeken met de klok mee lopen (van boven gezien), anders -1. */
    static float turn(List<float[]> p) {
        float s = 0;
        for (int i = 0; i < p.size(); i++) {
            float[] a = p.get(i), b = p.get((i + 1) % p.size());
            s += a[0] * b[2] - b[0] * a[2];
        }
        return s < 0 ? -1 : 1;
    }

    /** Muur i, dep meter naar binnen geschoven: {begin, einde}. */
    static float[][] inward(List<float[]> p, int i, float dep) {
        float[] a = p.get(i), b = p.get((i + 1) % p.size());
        float len = (float) Math.hypot(b[0] - a[0], b[2] - a[2]), k = len < .01f ? 0 : dep * turn(p) / len;
        float x = -(b[2] - a[2]) * k, z = (b[0] - a[0]) * k;
        return new float[][]{{a[0] + x, a[1], a[2] + z}, {b[0] + x, b[1], b[2] + z}};
    }

    /** Dichtste muur bij punt q op de vloer: {nummer, afstand}, of null als er geen muur naast ligt. */
    static float[] nearest(List<float[]> p, float[] q) {
        float[] best = null;
        for (int i = 0; i < p.size(); i++) {
            float[] a = p.get(i), b = p.get((i + 1) % p.size());
            float ux = b[0] - a[0], uz = b[2] - a[2], len = (float) Math.hypot(ux, uz);
            if (len < .05f) continue;
            float t = ((q[0] - a[0]) * ux + (q[2] - a[2]) * uz) / len;
            if (t < -.05f || t > len + .05f) continue;
            float d = Math.abs((q[0] - a[0]) * uz - (q[2] - a[2]) * ux) / len;
            if (best == null || d < best[1]) best = new float[]{i, d};
        }
        return best;
    }

    /** Plaats t op de oude muur a-b, uitgedrukt langs de nieuwe muur c-d, zodat het punt in de kamer hetzelfde blijft. */
    static float shift(float t, float[] a, float[] b, float[] c, float[] d) {
        float l = Math.max(.01f, (float) Math.hypot(b[0] - a[0], b[2] - a[2])), m = Math.max(.01f, (float) Math.hypot(d[0] - c[0], d[2] - c[2]));
        float x = a[0] + (b[0] - a[0]) / l * t, z = a[2] + (b[2] - a[2]) / l * t;
        return Math.max(0, Math.min(m, ((x - c[0]) * (d[0] - c[0]) + (z - c[2]) * (d[2] - c[2])) / m));
    }
}
