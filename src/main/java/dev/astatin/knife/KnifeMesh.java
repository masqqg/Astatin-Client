package dev.astatin.knife;

import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A baked set of coloured quads. A model is built once at class load and then
 * reused every frame, so the renderer never allocates geometry.
 *
 * <p>The knife is drawn with the debug quads pipeline: translucent blending,
 * depth tested but no depth write. That makes ordering matter, so {@link #sort()}
 * stores the quads back to front once the model is complete.
 */
public final class KnifeMesh {
    public static final class Quad {
        public final float[] x = new float[4];
        public final float[] y = new float[4];
        public final float[] z = new float[4];
        /** One colour per corner, so a face can carry a baked lighting gradient. */
        public final int[] colour = new int[4];
        final float depth;

        private Quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int[] colours) {
            Vector3f[] corners = {a, b, c, d};
            float sum = 0f;
            for (int i = 0; i < 4; i++) {
                x[i] = corners[i].x;
                y[i] = corners[i].y;
                z[i] = corners[i].z;
                sum += corners[i].z;
                colour[i] = colours[i];
            }
            this.depth = sum * 0.25f;
        }
    }

    private final List<Quad> quads = new ArrayList<>();

    public List<Quad> quads() {
        return quads;
    }

    /** Back to front, so a pipeline without depth writes still looks solid. */
    public KnifeMesh sort() {
        quads.sort(Comparator.comparingDouble((Quad quad) -> quad.depth).reversed());
        return this;
    }

    public void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int argb) {
        quads.add(new Quad(a, b, c, d, new int[]{argb, argb, argb, argb}));
    }

    public void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                     int colourA, int colourB, int colourC, int colourD) {
        quads.add(new Quad(a, b, c, d, new int[]{colourA, colourB, colourC, colourD}));
    }

    public void tri(Vector3f a, Vector3f b, Vector3f c, int argb) {
        quad(a, b, c, c, argb);
    }

    /**
     * A cap triangle of a fan: the centre corner is lit brighter than the rim so
     * a flat outline still reads as a beveled, forged surface.
     */
    private void fan(Vector3f center, Vector3f a, Vector3f b, int cap,
                     float centerLight, float rimLight) {
        int lit = shade(cap, centerLight);
        int rim = shade(cap, rimLight);
        quad(center, a, b, b, lit, rim, rim, rim);
    }

    /**
     * Extrudes a flat outline (pairs of {@code z, y}) along the X axis. The rim
     * is shaded by its direction so a blade reads as beveled metal.
     */
    public void extrude(float[][] outline, float halfThickness, int cap, int rim) {
        int count = outline.length;
        if (count < 3) {
            return;
        }
        float centerZ = 0f;
        float centerY = 0f;
        for (float[] point : outline) {
            centerZ += point[0];
            centerY += point[1];
        }
        centerZ /= count;
        centerY /= count;
        Vector3f backCenter = new Vector3f(-halfThickness, centerY, centerZ);
        Vector3f frontCenter = new Vector3f(halfThickness, centerY, centerZ);

        for (int i = 0; i < count; i++) {
            float[] a = outline[i];
            float[] b = outline[(i + 1) % count];
            float dz = b[0] - a[0];
            float dy = b[1] - a[1];
            float length = (float) Math.sqrt(dz * dz + dy * dy);
            if (length < 1e-5f) {
                continue;
            }
            float normalZ = -dy / length;
            float normalY = dz / length;
            float light = 0.52f + 0.28f * Math.max(0f, normalY) + 0.20f * Math.max(0f, normalZ);

            Vector3f aBack = new Vector3f(-halfThickness, a[1], a[0]);
            Vector3f bBack = new Vector3f(-halfThickness, b[1], b[0]);
            Vector3f bFront = new Vector3f(halfThickness, b[1], b[0]);
            Vector3f aFront = new Vector3f(halfThickness, a[1], a[0]);

            quad(aBack, bBack, bFront, aFront, shade(rim, light));
            fan(frontCenter, aFront, bFront, cap, 1.14f, 0.72f);
            fan(backCenter, bBack, aBack, cap, 0.80f, 0.52f);
        }
    }

    /** A flat bar following a centre line, used for handles and spines. */
    public void bar(float[][] centerline, float halfWidth, float halfThickness, int cap, int rim) {
        extrude(barOutline(centerline, halfWidth), halfThickness, cap, rim);
    }

    public static float[][] barOutline(float[][] line, float halfWidth) {
        int count = line.length;
        float[][] left = new float[count][];
        float[][] right = new float[count][];
        for (int i = 0; i < count; i++) {
            float[] previous = line[Math.max(0, i - 1)];
            float[] next = line[Math.min(count - 1, i + 1)];
            float tz = next[0] - previous[0];
            float ty = next[1] - previous[1];
            float length = (float) Math.sqrt(tz * tz + ty * ty);
            if (length < 1e-5f) {
                length = 1f;
            }
            float nz = -ty / length;
            float ny = tz / length;
            left[i] = new float[]{line[i][0] + nz * halfWidth, line[i][1] + ny * halfWidth};
            right[i] = new float[]{line[i][0] - nz * halfWidth, line[i][1] - ny * halfWidth};
        }
        float[][] outline = new float[count * 2][];
        for (int i = 0; i < count; i++) {
            outline[i] = left[i];
        }
        for (int i = 0; i < count; i++) {
            outline[count + i] = right[count - 1 - i];
        }
        return outline;
    }

    /** Finger ring: an extruded annulus lying in the YZ plane. */
    public void ring(float centerZ, float centerY, float outer, float inner,
                     float halfThickness, int cap, int rim, int segments) {
        for (int i = 0; i < segments; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / segments);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segments);
            float cos0 = (float) Math.cos(a0);
            float sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1);
            float sin1 = (float) Math.sin(a1);

            Vector3f outerBack0 = new Vector3f(-halfThickness, centerY + outer * sin0, centerZ + outer * cos0);
            Vector3f outerBack1 = new Vector3f(-halfThickness, centerY + outer * sin1, centerZ + outer * cos1);
            Vector3f outerFront0 = new Vector3f(halfThickness, centerY + outer * sin0, centerZ + outer * cos0);
            Vector3f outerFront1 = new Vector3f(halfThickness, centerY + outer * sin1, centerZ + outer * cos1);
            Vector3f innerBack0 = new Vector3f(-halfThickness, centerY + inner * sin0, centerZ + inner * cos0);
            Vector3f innerBack1 = new Vector3f(-halfThickness, centerY + inner * sin1, centerZ + inner * cos1);
            Vector3f innerFront0 = new Vector3f(halfThickness, centerY + inner * sin0, centerZ + inner * cos0);
            Vector3f innerFront1 = new Vector3f(halfThickness, centerY + inner * sin1, centerZ + inner * cos1);

            quad(outerFront0, outerFront1, innerFront1, innerFront0,
                    shade(cap, 0.86f), shade(cap, 0.86f), shade(cap, 1.10f), shade(cap, 1.10f));
            quad(outerBack0, innerBack0, innerBack1, outerBack1, shade(cap, 0.70f));
            quad(outerBack0, outerBack1, outerFront1, outerFront0, shade(rim, 0.92f));
            quad(innerBack0, innerFront0, innerFront1, innerBack1, shade(rim, 0.62f));
        }
    }

    /** Small solid cylinder stud, used for the pivot screws. */
    public void disc(float centerZ, float centerY, float radius, float halfThickness,
                     int cap, int rim, int segments) {
        Vector3f backCenter = new Vector3f(-halfThickness, centerY, centerZ);
        Vector3f frontCenter = new Vector3f(halfThickness, centerY, centerZ);
        for (int i = 0; i < segments; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / segments);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segments);
            float cos0 = (float) Math.cos(a0);
            float sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1);
            float sin1 = (float) Math.sin(a1);
            Vector3f back0 = new Vector3f(-halfThickness, centerY + radius * sin0, centerZ + radius * cos0);
            Vector3f back1 = new Vector3f(-halfThickness, centerY + radius * sin1, centerZ + radius * cos1);
            Vector3f front0 = new Vector3f(halfThickness, centerY + radius * sin0, centerZ + radius * cos0);
            Vector3f front1 = new Vector3f(halfThickness, centerY + radius * sin1, centerZ + radius * cos1);

            fan(frontCenter, front0, front1, cap, 1.16f, 0.78f);
            fan(backCenter, back1, back0, cap, 0.82f, 0.54f);
            quad(back0, back1, front1, front0, shade(rim, 0.85f));
        }
    }

    /** Rotates an outline around the X axis at the origin. */
    public static float[][] rotated(float[][] outline, float degrees) {
        double radians = Math.toRadians(degrees);
        float cos = (float) Math.cos(radians);
        float sin = (float) Math.sin(radians);
        float[][] result = new float[outline.length][];
        for (int i = 0; i < outline.length; i++) {
            float z = outline[i][0];
            float y = outline[i][1];
            result[i] = new float[]{z * cos - y * sin, z * sin + y * cos};
        }
        return result;
    }

    public static int shade(int argb, float factor) {
        int alpha = (argb >>> 24) & 0xFF;
        int red = (argb >> 16) & 0xFF;
        int green = (argb >> 8) & 0xFF;
        int blue = argb & 0xFF;
        red = Math.min(255, Math.round(red * factor));
        green = Math.min(255, Math.round(green * factor));
        blue = Math.min(255, Math.round(blue * factor));
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }
}
