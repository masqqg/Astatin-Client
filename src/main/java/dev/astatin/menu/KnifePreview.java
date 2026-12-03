package dev.astatin.menu;

import dev.astatin.knife.KnifeModel;
import dev.astatin.render.Render2D;

/** Wireframe silhouettes of the knife models, drawn inside a menu tile. */
public final class KnifePreview {
    private KnifePreview() {
    }

    public static void draw(Render2D r, KnifeModel model, float left, float top, float width, float height,
                            int accent, int muted) {
        switch (model) {
            case KARAMBIT -> karambit(r, left, top, width, height, accent, muted);
            case BUTTERFLY -> butterfly(r, left, top, width, height, accent, muted);
        }
    }

    private static void karambit(Render2D r, float x, float y, float w, float h, int accent, int muted) {
        float scale = Math.min(w, h);
        float ox = x + w * 0.52f;
        float oy = y + h * 0.46f;

        // handle sweeping down to the finger ring
        curve(r, new float[][]{
                {-0.02f, 0.20f},
                {-0.10f, 0.10f},
                {-0.13f, -0.03f},
                {-0.10f, -0.15f}
        }, ox, oy, scale, Math.max(2.0f, scale * 0.05f), muted);
        r.circleStroke(ox - 0.07f * scale, oy + 0.28f * scale, 0.075f * scale, Math.max(1.6f, scale * 0.035f), muted);

        // talon blade
        curve(r, new float[][]{
                {-0.01f, 0.15f},
                {0.12f, 0.12f},
                {0.23f, 0.02f},
                {0.29f, -0.13f},
                {0.27f, -0.27f}
        }, ox, oy, scale, Math.max(2.2f, scale * 0.055f), accent);
        r.circle(ox + 0.02f * scale, oy + 0.13f * scale, Math.max(1.2f, scale * 0.03f), accent);
    }

    private static void butterfly(Render2D r, float x, float y, float w, float h, int accent, int muted) {
        float scale = Math.min(w, h);
        float ox = x + w * 0.5f;
        float oy = y + h * 0.55f;
        float bladeWidth = Math.max(2.6f, scale * 0.065f);
        float handleWidth = Math.max(3.2f, scale * 0.08f);

        // blade pointing up with a clipped tip
        r.line(ox, oy - 0.02f * scale, ox, oy - 0.44f * scale, bladeWidth, accent);
        r.line(ox, oy - 0.26f * scale, ox + 0.06f * scale, oy - 0.42f * scale, bladeWidth * 0.7f, accent);

        // the two handles opening into a V
        r.line(ox, oy, ox - 0.23f * scale, oy + 0.24f * scale, handleWidth, muted);
        r.line(ox, oy, ox + 0.23f * scale, oy + 0.19f * scale, handleWidth, muted);
        r.line(ox - 0.06f * scale, oy + 0.07f * scale, ox - 0.19f * scale, oy + 0.19f * scale,
                bladeWidth * 0.5f, accent);
        r.line(ox + 0.06f * scale, oy + 0.05f * scale, ox + 0.19f * scale, oy + 0.15f * scale,
                bladeWidth * 0.5f, accent);

        r.circle(ox, oy, Math.max(2.0f, scale * 0.055f), muted);
        r.circle(ox, oy, Math.max(1.0f, scale * 0.024f), accent);
    }

    private static void curve(Render2D r, float[][] points, float ox, float oy, float scale, float width, int color) {
        for (int i = 0; i < points.length - 1; i++) {
            float[] a = points[i];
            float[] b = points[i + 1];
            r.line(ox + a[0] * scale, oy + a[1] * scale,
                    ox + b[0] * scale, oy + b[1] * scale, width, color);
        }
    }
}
