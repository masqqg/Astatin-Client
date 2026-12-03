package dev.astatin.preview;

import dev.astatin.knife.KnifeMesh;
import dev.astatin.knife.KnifeMeshes;
import dev.astatin.knife.KnifeModel;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;

/**
 * Offline preview renderer for the knife models.
 *
 * <p>It draws the exact quads the mod submits with the exact pose chain from
 * {@code SwordModels} on top of vanilla's first person hand transform
 * (translate(0.56, -0.52, -0.72) after the vanilla look-bob rotations), so a
 * frame here is what the game shows. No Minecraft client is involved: the mod's
 * geometry classes and JOML are all it needs.
 *
 * <pre>
 * javac -d /tmp/prev -cp &lt;joml.jar&gt; src/main/java/dev/astatin/knife/*.java \
 *     tools/preview/dev/astatin/preview/KnifePreviewRender.java
 * java -cp /tmp/prev:&lt;joml.jar&gt; dev.astatin.preview.KnifePreviewRender preview
 * </pre>
 */
public final class KnifePreviewRender {
    /** Supersampling factor: the frame is rendered big, then box filtered down. */
    private static final int SS = 3;
    private static final float FOV = 70f;
    private static final float NEAR = 0.01f;
    /** Vanilla applies this before asking for the item, in camera space. */
    private static final float HAND_X = 0.56f;
    private static final float HAND_Y = -0.52f;
    private static final float HAND_Z = -0.72f;
    private static final float EYE_HEIGHT = 1.62f;

    // Pose values mirrored from SwordModels so the previews follow the code.
    private static float YAW = 180f - 84f;
    private static float PITCH = -30f;
    private static float ROLL = -40f;
    private static float SCALE = 0.80f;
    private static float TX = -0.14f;
    private static float TY = 0.16f;

    private KnifePreviewRender() {
    }

    // ---------------------------------------------------------------- matrices

    /** Row major 4x4. */
    static final class Mat {
        final float[] m;

        Mat(float[] m) {
            this.m = m;
        }

        static Mat id() {
            return new Mat(new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1});
        }

        Mat mul(Mat b) {
            float[] r = new float[16];
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 4; j++) {
                    float sum = 0f;
                    for (int k = 0; k < 4; k++) {
                        sum += m[i * 4 + k] * b.m[k * 4 + j];
                    }
                    r[i * 4 + j] = sum;
                }
            }
            return new Mat(r);
        }

        Mat translate(float x, float y, float z) {
            float[] r = m.clone();
            for (int i = 0; i < 3; i++) {
                r[i * 4 + 3] = m[i * 4] * x + m[i * 4 + 1] * y + m[i * 4 + 2] * z + m[i * 4 + 3];
            }
            return new Mat(r);
        }

        Mat scale(float s) {
            float[] r = m.clone();
            for (int i = 0; i < 3; i++) {
                r[i * 4] *= s;
                r[i * 4 + 1] *= s;
                r[i * 4 + 2] *= s;
            }
            return new Mat(r);
        }

        Mat rotX(float degrees) {
            double a = Math.toRadians(degrees);
            float c = (float) Math.cos(a);
            float s = (float) Math.sin(a);
            return mul(new Mat(new float[]{1, 0, 0, 0, 0, c, -s, 0, 0, s, c, 0, 0, 0, 0, 1}));
        }

        Mat rotY(float degrees) {
            double a = Math.toRadians(degrees);
            float c = (float) Math.cos(a);
            float s = (float) Math.sin(a);
            return mul(new Mat(new float[]{c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0, 0, 0, 0, 1}));
        }

        Mat rotZ(float degrees) {
            double a = Math.toRadians(degrees);
            float c = (float) Math.cos(a);
            float s = (float) Math.sin(a);
            return mul(new Mat(new float[]{c, -s, 0, 0, s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}));
        }

        void point(float x, float y, float z, float[] out) {
            out[0] = m[0] * x + m[1] * y + m[2] * z + m[3];
            out[1] = m[4] * x + m[5] * y + m[6] * z + m[7];
            out[2] = m[8] * x + m[9] * y + m[10] * z + m[11];
        }
    }

    // ------------------------------------------------------------------ canvas

    static final class Frame {
        final int width;
        final int height;
        final int[] colour;
        final float[] depth;

        Frame(int width, int height) {
            this.width = width;
            this.height = height;
            this.colour = new int[width * height];
            this.depth = new float[width * height];
            Arrays.fill(depth, Float.MAX_VALUE);
        }

        void plot(int index, int red, int green, int blue, float alpha) {
            int existing = colour[index];
            if (alpha >= 0.999f) {
                colour[index] = (0xFF << 24) | (red << 16) | (green << 8) | blue;
                return;
            }
            int er = (existing >> 16) & 0xFF;
            int eg = (existing >> 8) & 0xFF;
            int eb = existing & 0xFF;
            int nr = Math.round(er + (red - er) * alpha);
            int ng = Math.round(eg + (green - eg) * alpha);
            int nb = Math.round(eb + (blue - eb) * alpha);
            colour[index] = (0xFF << 24) | (nr << 16) | (ng << 8) | nb;
        }
    }

    private static float tanHalf() {
        return (float) Math.tan(Math.toRadians(FOV * 0.5));
    }

    // ------------------------------------------------------------------- scene

    /** Draws the sky and the grass field the knife is held over. */
    static void background(Frame f) {
        float half = tanHalf();
        float aspect = (float) f.width / f.height;
        for (int y = 0; y < f.height; y++) {
            for (int x = 0; x < f.width; x++) {
                float dx = ((x + 0.5f) / f.width * 2f - 1f) * half * aspect;
                float dy = (1f - (y + 0.5f) / f.height * 2f) * half;
                float dz = -1f;
                float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                dx /= length;
                dy /= length;
                dz /= length;

                int argb;
                if (dy < -0.0001f) {
                    float t = -EYE_HEIGHT / dy;
                    argb = grass(dx * t, dz * t);
                } else {
                    argb = sky(dx, dy, dz);
                }
                f.colour[y * f.width + x] = argb;
            }
        }
    }

    private static int sky(float dx, float dy, float dz) {
        float t = clamp01(dy * 1.35f);
        int top = mixRgb(0xFF4F8BE8, 0xFF9EC9F5, t);
        int horizon = 0xFFDCEEFF;
        int rgb = mixRgb(horizon, top, clamp01(t * 1.6f - 0.15f));

        // Flat blocky clouds on a plane high above, like vanilla's cloud layer.
        if (dy > 0.06f) {
            float plane = 320f / dy;
            float cx = dx * plane;
            float cz = dz * plane;
            float cell = 61f;
            int gx = (int) Math.floor(cx / cell);
            int gz = (int) Math.floor(cz / cell);
            if (hash(gx, gz) > 0.74f) {
                float fx = cx / cell - gx;
                float fz = cz / cell - gz;
                float edge = Math.min(Math.min(fx, 1f - fx), Math.min(fz, 1f - fz));
                float cover = clamp01(edge * 9f) * clamp01((dy - 0.06f) * 9f);
                rgb = mixRgb(rgb, 0xFFFBFDFF, cover * 0.6f);
            }
        }
        return 0xFF000000 | rgb;
    }

    /** Minecraft-ish grass top: per block tint, 16x16 texels, dark block seams. */
    private static int grass(float x, float z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        float fx = x - bx;
        float fz = z - bz;
        float variation = hash(bx, bz);
        int base = mixRgb(0xFF5E9138, 0xFF7CB24A, variation);
        float texel = hash(bx * 16 + (int) (fx * 16f), bz * 16 + (int) (fz * 16f));
        base = mixRgb(base, mixRgb(0xFF46702B, 0xFF8FC457, texel), 0.45f);
        float seam = Math.min(Math.min(fx, 1f - fx), Math.min(fz, 1f - fz));
        if (seam < 0.02f) {
            base = mixRgb(base, 0xFF3B5F24, 0.55f);
        }
        float distance = (float) Math.sqrt(x * x + z * z);
        float fog = clamp01((distance - 16f) / 48f);
        return 0xFF000000 | mixRgb(base, 0xFFCFE6FA, fog * 0.75f);
    }

    // ---------------------------------------------------------------- geometry

    static void drawMesh(Frame f, Mat world, KnifeMesh mesh) {
        for (KnifeMesh.Quad quad : mesh.quads()) {
            float[][] local = new float[4][];
            float[] colours = new float[16];
            for (int i = 0; i < 4; i++) {
                local[i] = new float[]{quad.x[i], quad.y[i], quad.z[i]};
                colours[i * 4] = (quad.colour[i] >> 16) & 0xFF;
                colours[i * 4 + 1] = (quad.colour[i] >> 8) & 0xFF;
                colours[i * 4 + 2] = quad.colour[i] & 0xFF;
                colours[i * 4 + 3] = ((quad.colour[i] >>> 24) & 0xFF) / 255f;
            }
            drawPolygon(f, world, local, colours, true);
        }
    }

    /**
     * Clips a convex polygon against the near plane and rasterises it. Vertices
     * are {@code x, y, z, r, g, b} so the baked gradient survives clipping.
     */
    static void drawPolygon(Frame f, Mat world, float[][] local, float[] colours,
                            boolean writeDepth) {
        float[] buffer = new float[4 * 8];
        float[] camera = new float[3];
        for (int i = 0; i < 4; i++) {
            world.point(local[i][0], local[i][1], local[i][2], camera);
            buffer[i * 8] = camera[0];
            buffer[i * 8 + 1] = camera[1];
            buffer[i * 8 + 2] = camera[2];
            buffer[i * 8 + 3] = colours[i * 4];
            buffer[i * 8 + 4] = colours[i * 4 + 1];
            buffer[i * 8 + 5] = colours[i * 4 + 2];
            buffer[i * 8 + 6] = colours[i * 4 + 3];
        }
        float[] clipped = new float[10 * 8];
        int count = clipNear(buffer, 4, clipped);
        if (count < 3) {
            return;
        }
        for (int i = 1; i + 1 < count; i++) {
            triangle(f, clipped, 0, i, i + 1, writeDepth);
        }
    }

    private static int clipNear(float[] in, int n, float[] out) {
        int count = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            int offsetA = i * 8;
            int offsetB = j * 8;
            float az = in[offsetA + 2];
            float bz = in[offsetB + 2];
            boolean aIn = az <= -NEAR;
            boolean bIn = bz <= -NEAR;
            if (aIn) {
                System.arraycopy(in, offsetA, out, count * 8, 8);
                count++;
            }
            if (aIn != bIn) {
                float t = (-NEAR - az) / (bz - az);
                int target = count * 8;
                for (int c = 0; c < 8; c++) {
                    out[target + c] = in[offsetA + c] + (in[offsetB + c] - in[offsetA + c]) * t;
                }
                count++;
            }
        }
        return count;
    }

    private static void triangle(Frame f, float[] points, int i0, int i1, int i2,
                                 boolean writeDepth) {
        float half = tanHalf();
        float aspect = (float) f.width / f.height;
        int[] index = {i0, i1, i2};
        float[] sx = new float[3];
        float[] sy = new float[3];
        float[] invZ = new float[3];
        float[] red = new float[3];
        float[] green = new float[3];
        float[] blue = new float[3];
        float[] alpha = new float[3];
        for (int k = 0; k < 3; k++) {
            int offset = index[k] * 8;
            float x = points[offset];
            float y = points[offset + 1];
            float z = points[offset + 2];
            float iw = 1f / -z;
            invZ[k] = iw;
            sx[k] = (x * iw / (half * aspect) * 0.5f + 0.5f) * f.width;
            sy[k] = (0.5f - y * iw / half * 0.5f) * f.height;
            red[k] = points[offset + 3];
            green[k] = points[offset + 4];
            blue[k] = points[offset + 5];
            alpha[k] = points[offset + 6];
        }
        float area = (sx[1] - sx[0]) * (sy[2] - sy[0]) - (sx[2] - sx[0]) * (sy[1] - sy[0]);
        if (Math.abs(area) < 1e-7f) {
            return;
        }
        if (area < 0f) {
            swap(sx);
            swap(sy);
            swap(invZ);
            swap(red);
            swap(green);
            swap(blue);
            swap(alpha);
            area = -area;
        }
        int minX = Math.max(0, (int) Math.floor(Math.min(sx[0], Math.min(sx[1], sx[2]))));
        int maxX = Math.min(f.width - 1, (int) Math.ceil(Math.max(sx[0], Math.max(sx[1], sx[2]))));
        int minY = Math.max(0, (int) Math.floor(Math.min(sy[0], Math.min(sy[1], sy[2]))));
        int maxY = Math.min(f.height - 1, (int) Math.ceil(Math.max(sy[0], Math.max(sy[1], sy[2]))));
        for (int y = minY; y <= maxY; y++) {
            float py = y + 0.5f;
            for (int x = minX; x <= maxX; x++) {
                float px = x + 0.5f;
                float w0 = ((sx[1] - px) * (sy[2] - py) - (sx[2] - px) * (sy[1] - py)) / area;
                float w1 = ((sx[2] - px) * (sy[0] - py) - (sx[0] - px) * (sy[2] - py)) / area;
                float w2 = 1f - w0 - w1;
                if (w0 < -0.0005f || w1 < -0.0005f || w2 < -0.0005f) {
                    continue;
                }
                float iw = w0 * invZ[0] + w1 * invZ[1] + w2 * invZ[2];
                if (iw <= 0f) {
                    continue;
                }
                float depth = 1f / iw;
                int pixel = y * f.width + x;
                if (depth >= f.depth[pixel]) {
                    continue;
                }
                float coverage = w0 * alpha[0] + w1 * alpha[1] + w2 * alpha[2];
                if (coverage <= 0.002f) {
                    continue;
                }
                f.plot(pixel,
                        pixelColour(red, w0, w1, w2),
                        pixelColour(green, w0, w1, w2),
                        pixelColour(blue, w0, w1, w2),
                        coverage);
                if (writeDepth || coverage >= 0.999f) {
                    f.depth[pixel] = depth;
                }
            }
        }
    }

    private static int pixelColour(float[] colours, float w0, float w1, float w2) {
        float value = w0 * colours[0] + w1 * colours[1] + w2 * colours[2];
        return value < 0f ? 0 : (value > 255f ? 255 : Math.round(value));
    }

    private static void swap(float[] values) {
        float temp = values[1];
        values[1] = values[2];
        values[2] = temp;
    }

    // ------------------------------------------------------------------ poses

    // The same slash tracks as SwordModels.
    private static final float[] SLASH_ROLL = {0f, -14f, -30f, -10f, 46f, 62f, 34f, 10f, 0f};
    private static final float[] SLASH_PITCH = {0f, 6f, 14f, 4f, -22f, -30f, -12f, -2f, 0f};
    private static final float[] SLASH_YAW = {0f, -6f, -12f, 0f, 16f, 24f, 12f, 2f, 0f};
    private static final float[] SLASH_X = {0f, 0.008f, 0.016f, -0.004f, -0.045f, -0.062f, -0.030f, -0.008f, 0f};
    private static final float[] SLASH_Y = {0f, 0.014f, 0.024f, 0.004f, -0.022f, -0.034f, -0.014f, -0.004f, 0f};
    private static final float[] SLASH_Z = {0f, -0.012f, -0.022f, 0.006f, 0.028f, 0.034f, 0.016f, 0.004f, 0f};
    private static final float[][] SIDES = {{1f, 0f}, {-1f, 0f}, {0f, 1f}, {0f, -1f}};

    static float curve(float[] keys, float progress) {
        int last = keys.length - 1;
        float x = clamp01(progress) * last;
        int index = Math.min(last - 1, (int) Math.floor(x));
        float f = x - index;
        float f2 = f * f;
        float f3 = f2 * f;
        float p0 = keys[index];
        float p1 = keys[index + 1];
        float m0 = tangent(keys, index);
        float m1 = tangent(keys, index + 1);
        return (2f * f3 - 3f * f2 + 1f) * p0
                + (f3 - 2f * f2 + f) * m0
                + (-2f * f3 + 3f * f2) * p1
                + (f3 - f2) * m1;
    }

    static float tangent(float[] keys, int index) {
        if (index <= 0 || index >= keys.length - 1) {
            return 0f;
        }
        return (keys[index + 1] - keys[index - 1]) * 0.5f;
    }

    /** The pose chain from {@code SwordModels}, plus the swing curve. */
    static Mat knifePose(float yaw, float pitch, float roll, float scale, float swing) {
        Mat pose = Mat.id();
        pose = pose.translate(TX, TY, 0.02f);
        pose = pose.rotY(yaw);
        pose = pose.rotX(pitch);
        pose = pose.rotZ(roll);
        if (swing > 0.0005f) {
            pose = pose.rotZ(curve(SLASH_ROLL, swing));
            pose = pose.rotX(curve(SLASH_PITCH, swing));
            pose = pose.rotY(curve(SLASH_YAW, swing));
            pose = pose.translate(curve(SLASH_X, swing), curve(SLASH_Y, swing), curve(SLASH_Z, swing));
        }
        pose = pose.scale(scale);
        pose = pose.translate(0f, 0f, -0.02f);
        return Mat.id().translate(HAND_X, HAND_Y, HAND_Z).mul(pose);
    }

    // ------------------------------------------------------------------ scenes

    /** Per model hold: the butterfly is longer, so it sits smaller and further left. */
    static void applyPose(KnifeModel model) {
        float[] pose = model == KnifeModel.BUTTERFLY
                ? new float[]{-80f, -22f, -26f, 0.72f, -0.17f, 0.26f}
                : new float[]{-84f, -30f, -40f, 0.70f, -0.12f, 0.24f};
        YAW = pose[0];
        PITCH = pose[1];
        ROLL = pose[2];
        SCALE = pose[3];
        TX = pose[4];
        TY = pose[5];
    }

    static BufferedImage firstPerson(KnifeModel model, float swing, int width, int height) {
        applyPose(model);
        Frame frame = new Frame(width * SS, height * SS);
        background(frame);
        float breath = (float) Math.sin(12f * 0.13f);
        Mat pose = knifePose(YAW + breath * 1.4f, PITCH + breath * 2.2f, ROLL, SCALE, swing);
        drawMesh(frame, pose, KnifeMeshes.get(model));
        return downsample(frame, width, height);
    }

    /** Showcase angle: the whole knife in frame, like a promo screenshot. */
    static BufferedImage showcase(KnifeModel model, int width, int height) {
        Frame frame = new Frame(width * SS, height * SS);
        background(frame);
        Mat pose = Mat.id()
                .translate(0.10f, 0.02f, -0.66f)
                .rotY(-64f)
                .rotX(-14f)
                .rotZ(26f)
                .scale(0.95f);
        drawMesh(frame, pose, KnifeMeshes.get(model));
        return downsample(frame, width, height);
    }

    static BufferedImage swingSheet(KnifeModel model, int columns, int rows, int tileWidth, int tileHeight) {
        BufferedImage sheet = new BufferedImage(tileWidth * columns, tileHeight * rows, BufferedImage.TYPE_INT_RGB);
        float[] progress = {0.02f, 0.14f, 0.26f, 0.38f, 0.50f, 0.62f, 0.76f, 0.92f};
        for (int i = 0; i < columns * rows; i++) {
            BufferedImage tile = firstPerson(model, progress[Math.min(i, progress.length - 1)],
                    tileWidth, tileHeight);
            sheet.getGraphics().drawImage(tile, (i % columns) * tileWidth, (i / columns) * tileHeight, null);
        }
        return sheet;
    }

    static BufferedImage shockwavesScene(int width, int height) {
        Frame frame = new Frame(width * SS, height * SS);
        background(frame);
        // Looking 16 degrees down: the field lies ahead of the camera on -Z.
        Mat ground = Mat.id().rotX(16f);
        int radius = 6;
        float fieldRadius = 6f;
        float alpha = 0.34f;
        float time = 3.4f;
        float pulse = 0.42f;
        float front = fieldRadius * pulse;

        for (int dz = -radius - 1; dz <= radius + 1; dz++) {
            for (int dx = -radius - 1; dx <= radius + 1; dx++) {
                float cx = dx + 0.5f;
                float cz = dz + 0.5f;
                float distance = (float) Math.sqrt(cx * cx + cz * cz);
                if (distance > fieldRadius) {
                    continue;
                }
                float ripple = 0.45f + 0.55f * (float) Math.sin(distance * 1.15f - time * 2.8f);
                float gap = Math.abs(distance - front);
                float boost = Math.max(0f, 1f - gap / 1.4f) * (1f - pulse);
                float strength = Math.min(0.65f, alpha * (0.95f + 0.15f * ripple + 0.9f * boost));
                if (strength < 0.004f) {
                    continue;
                }
                int rgb = mixRgb(0x1E63FF, 0x5FB0FF, clamp01(ripple));
                if (boost > 0f) {
                    rgb = mixRgb(rgb, 0xEAF6FF, clamp01(boost));
                }
                float y = -EYE_HEIGHT + 0.035f;
                float shade = 0.82f + 0.36f * hash(dx, dz);
                float tint = strength * shade;
                flat(frame, ground,
                        new float[][]{
                                {dx + 0.045f, y, -(dz + 0.045f)},
                                {dx + 0.955f, y, -(dz + 0.045f)},
                                {dx + 0.955f, y, -(dz + 0.955f)},
                                {dx + 0.045f, y, -(dz + 0.955f)}},
                        rgb, tint);
                walls(frame, ground, dx, dz, y, fieldRadius, rgb, tint);
            }
        }
        ring(frame, ground, fieldRadius - 0.06f, fieldRadius + 0.02f, 0xBFE3FF, alpha * 1.05f);
        float fade = 1f - pulse;
        ring(frame, ground, Math.max(0.2f, front - 0.18f), front + 0.10f, 0xEAF6FF, alpha * 1.5f * fade);
        return downsample(frame, width, height);
    }

    private static void walls(Frame f, Mat world, int dx, int dz, float top, float fieldRadius,
                              int rgb, float alpha) {
        float height = 1.20f;
        for (float[] side : SIDES) {
            float nx = dx + 0.5f + side[0];
            float nz = dz + 0.5f + side[1];
            if (Math.sqrt(nx * nx + nz * nz) <= fieldRadius) {
                continue;
            }
            float x0;
            float z0;
            float x1;
            float z1;
            if (side[0] != 0f) {
                float plane = side[0] > 0f ? dx + 1f : dx;
                x0 = plane;
                x1 = plane;
                z0 = dz;
                z1 = dz + 1f;
            } else {
                float plane = side[1] > 0f ? dz + 1f : dz;
                z0 = plane;
                z1 = plane;
                x0 = dx;
                x1 = dx + 1f;
            }
            wall(f, world, new float[][]{
                    {x0, top + 0.02f, -z0},
                    {x1, top + 0.02f, -z1},
                    {x1, top + 0.02f + height, -z1},
                    {x0, top + 0.02f + height, -z0}}, rgb, Math.min(0.80f, alpha * 1.5f));
        }
    }

    private static void ring(Frame f, Mat world, float inner, float outer, int rgb, float alpha) {
        float y = -EYE_HEIGHT + 0.065f;
        int segments = 96;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2.0 * i / segments;
            double a1 = Math.PI * 2.0 * (i + 1) / segments;
            flat(f, world,
                    new float[][]{
                            {(float) (inner * Math.cos(a0)), y, (float) (-inner * Math.sin(a0))},
                            {(float) (outer * Math.cos(a0)), y, (float) (-outer * Math.sin(a0))},
                            {(float) (outer * Math.cos(a1)), y, (float) (-outer * Math.sin(a1))},
                            {(float) (inner * Math.cos(a1)), y, (float) (-inner * Math.sin(a1))}},
                    rgb, alpha);
        }
    }

    private static void flat(Frame f, Mat world, float[][] points, int rgb, float alpha) {
        float[] colours = new float[16];
        for (int i = 0; i < 4; i++) {
            colours[i * 4] = (rgb >> 16) & 0xFF;
            colours[i * 4 + 1] = (rgb >> 8) & 0xFF;
            colours[i * 4 + 2] = rgb & 0xFF;
            colours[i * 4 + 3] = alpha;
        }
        drawPolygon(f, world, points, colours, false);
    }

    /** Same rim wall as Shockwaves: bottom vertices solid, top vertices gone. */
    private static void wall(Frame f, Mat world, float[][] bottomEdge, int rgb, float alpha) {
        float[] colours = new float[16];
        for (int i = 0; i < 4; i++) {
            colours[i * 4] = (rgb >> 16) & 0xFF;
            colours[i * 4 + 1] = (rgb >> 8) & 0xFF;
            colours[i * 4 + 2] = rgb & 0xFF;
            colours[i * 4 + 3] = i < 2 ? alpha : 0f;
        }
        drawPolygon(f, world, bottomEdge, colours, false);
    }

    // ------------------------------------------------------------------- utils

    static BufferedImage downsample(Frame frame, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int red = 0;
                int green = 0;
                int blue = 0;
                for (int sy = 0; sy < SS; sy++) {
                    for (int sx = 0; sx < SS; sx++) {
                        int argb = frame.colour[(y * SS + sy) * frame.width + x * SS + sx];
                        red += (argb >> 16) & 0xFF;
                        green += (argb >> 8) & 0xFF;
                        blue += argb & 0xFF;
                    }
                }
                int samples = SS * SS;
                image.setRGB(x, y, ((red / samples) << 16) | ((green / samples) << 8) | (blue / samples));
            }
        }
        return image;
    }

    static float outCubic(float t) {
        float f = 1f - clamp01(t);
        return 1f - f * f * f;
    }

    static float inOutCubic(float t) {
        float f = clamp01(t);
        return f < 0.5f ? 4f * f * f * f : 1f - (float) Math.pow(-2f * f + 2f, 3f) / 2f;
    }

    static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    static int mixRgb(int from, int to, float t) {
        t = clamp01(t);
        int red = (int) (((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int green = (int) (((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int blue = (int) ((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return ((red << 16) | (green << 8) | blue) & 0xFFFFFF;
    }

    static float hash(int x, int z) {
        int h = x * 374761393 + z * 668265263;
        h = (h ^ (h >> 13)) * 1274126177;
        h ^= h >> 16;
        return (h & 0x7FFFFFFF) / (float) 0x7FFFFFFF;
    }

    // -------------------------------------------------------------------- main

    /** Renders pose candidates for one model into a comparison sheet. */
    static BufferedImage poseSheet(KnifeModel model, int columns, int rows, int tileWidth, int tileHeight) {
        float[][] candidates = {
                {-94f, -26f, -34f, 0.62f, -0.16f, 0.26f},
                {-84f, -30f, -46f, 0.58f, -0.14f, 0.30f},
                {-100f, -20f, -26f, 0.66f, -0.18f, 0.22f},
                {-90f, -35f, -40f, 0.55f, -0.12f, 0.32f},
                {-76f, -24f, -30f, 0.64f, -0.20f, 0.24f},
                {-96f, -32f, -52f, 0.60f, -0.16f, 0.28f}
        };
        BufferedImage sheet = new BufferedImage(tileWidth * columns, tileHeight * rows, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < columns * rows; i++) {
            float[] c = candidates[Math.min(i, candidates.length - 1)];
            YAW = c[0];
            PITCH = c[1];
            ROLL = c[2];
            SCALE = c[3];
            TX = c[4];
            TY = c[5];
            BufferedImage tile = firstPerson(model, 0f, tileWidth, tileHeight);
            sheet.getGraphics().drawImage(tile, (i % columns) * tileWidth, (i / columns) * tileHeight, null);
        }
        return sheet;
    }

    public static void main(String[] args) throws Exception {
        File directory = new File(args.length > 0 ? args[0] : "preview");
        directory.mkdirs();
        if (args.length > 1 && args[1].equals("sheet")) {
            write(poseSheet(KnifeModel.BUTTERFLY, 3, 2, 800, 450), new File(directory, "pose-candidates.png"));
            return;
        }

        write(firstPerson(KnifeModel.KARAMBIT, 0f, 1600, 900), new File(directory, "knife-karambit.png"));
        write(firstPerson(KnifeModel.BUTTERFLY, 0f, 1600, 900), new File(directory, "knife-butterfly.png"));
        write(showcase(KnifeModel.KARAMBIT, 1200, 900), new File(directory, "knife-karambit-showcase.png"));
        write(showcase(KnifeModel.BUTTERFLY, 1200, 900), new File(directory, "knife-butterfly-showcase.png"));
        write(swingSheet(KnifeModel.KARAMBIT, 4, 2, 800, 450), new File(directory, "knife-swing.png"));
        writeGif(swingFrames(KnifeModel.KARAMBIT, 640, 360, 24), new File(directory, "knife-swing.gif"), 35);
        writeGif(swingFrames(KnifeModel.BUTTERFLY, 640, 360, 24), new File(directory, "knife-swing-butterfly.gif"), 35);
        write(shockwavesScene(1600, 900), new File(directory, "shockwaves.png"));
        System.out.println("wrote previews to " + directory.getAbsolutePath());
    }

    /** Every frame of the slash, for a GIF that shows the timing. */
    static BufferedImage[] swingFrames(KnifeModel model, int width, int height, int count) {
        BufferedImage[] frames = new BufferedImage[count];
        for (int i = 0; i < count; i++) {
            frames[i] = firstPerson(model, i / (float) count, width, height);
        }
        return frames;
    }

    static void writeGif(BufferedImage[] frames, File file, int delayMs) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(file)) {
            writer.setOutput(out);
            writer.prepareWriteSequence(null);
            for (BufferedImage frame : frames) {
                ImageWriteParam param = writer.getDefaultWriteParam();
                IIOMetadata metadata = writer.getDefaultImageMetadata(
                        ImageTypeSpecifier.createFromRenderedImage(frame), param);
                configureGif(metadata, delayMs);
                writer.writeToSequence(new IIOImage(frame, null, metadata), param);
            }
            writer.endWriteSequence();
        }
        writer.dispose();
        System.out.println("  " + file.getName() + " " + frames.length + " frames");
    }

    private static void configureGif(IIOMetadata metadata, int delayMs) throws Exception {
        String format = metadata.getNativeMetadataFormatName();
        IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree(format);
        IIOMetadataNode control = node(root, "GraphicControlExtension");
        control.setAttribute("disposalMethod", "none");
        control.setAttribute("userInputFlag", "FALSE");
        control.setAttribute("transparentColorFlag", "FALSE");
        control.setAttribute("delayTime", String.valueOf(Math.max(2, delayMs / 10)));
        control.setAttribute("transparentColorIndex", "0");
        IIOMetadataNode extensions = node(root, "ApplicationExtensions");
        IIOMetadataNode header = new IIOMetadataNode("ApplicationExtension");
        header.setAttribute("applicationID", "NETSCAPE");
        header.setAttribute("authenticationCode", "2.0");
        header.setUserObject(new byte[]{0x1, 0x0, 0x0});
        extensions.appendChild(header);
        metadata.setFromTree(format, root);
    }

    private static IIOMetadataNode node(IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++) {
            if (root.item(i).getNodeName().equalsIgnoreCase(name)) {
                return (IIOMetadataNode) root.item(i);
            }
        }
        IIOMetadataNode created = new IIOMetadataNode(name);
        root.appendChild(created);
        return created;
    }

    private static void write(BufferedImage image, File file) throws Exception {
        ImageIO.write(image, "png", file);
        System.out.println("  " + file.getName() + " " + image.getWidth() + "x" + image.getHeight());
    }
}
