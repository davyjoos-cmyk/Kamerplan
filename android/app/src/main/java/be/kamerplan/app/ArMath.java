package be.kamerplan.app;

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
    static float[] height(float[] o, float[] d, float[] p, float y) {
        float len = d[0] * d[0] + d[2] * d[2];
        if (len < 1e-4f) return null;
        float q = ((p[0] - o[0]) * d[0] + (p[2] - o[2]) * d[2]) / len;
        if (q <= 0) return null;
        float miss = (float) Math.hypot(o[0] + d[0] * q - p[0], o[2] + d[2] * q - p[2]), h = o[1] + d[1] * q - y;
        return h > 1.5f && h < 8 ? new float[]{h, miss} : null;
    }
}
