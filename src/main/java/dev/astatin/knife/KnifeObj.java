package dev.astatin.knife;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Loads the Blender-authored knife meshes and bakes their lighting.
 *
 * <p>The game draws the knife with a flat colour pipeline, so the shading that a
 * normal renderer would do per pixel is baked here instead: every vertex gets the
 * material colour times a two light diffuse term plus a tight specular term. That
 * is what makes the beveled Blender geometry read as metal in game.
 */
public final class KnifeObj {
    private static final String ROOT = "/assets/astatin/models/knife/";

    // Key light from the upper left, fill from the right, view straight on.
    private static final float[] KEY = normalize(-0.45f, 0.55f, 0.70f);
    private static final float[] FILL = normalize(0.55f, -0.35f, 0.45f);
    private static final float[] VIEW = normalize(0.10f, 0.18f, -0.98f);
    private static final float[] HALF = normalize(KEY[0] + VIEW[0], KEY[1] + VIEW[1], KEY[2] + VIEW[2]);

    private KnifeObj() {
    }

    public static KnifeMesh load(String name) {
        Map<String, Integer> materials = readMaterials(name);
        KnifeMesh mesh = new KnifeMesh();
        List<float[]> positions = new ArrayList<>();
        List<float[]> normals = new ArrayList<>();

        try (InputStream stream = KnifeObj.class.getResourceAsStream(ROOT + name + ".obj")) {
            if (stream == null) {
                throw new IllegalStateException("Missing knife model " + ROOT + name + ".obj");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            int colour = 0xFFC0C0C0;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    continue;
                }
                if (line.startsWith("v ")) {
                    String[] parts = line.trim().split("\\s+");
                    positions.add(new float[]{
                            Float.parseFloat(parts[1]),
                            Float.parseFloat(parts[2]),
                            Float.parseFloat(parts[3])});
                } else if (line.startsWith("vn ")) {
                    String[] parts = line.trim().split("\\s+");
                    normals.add(new float[]{
                            Float.parseFloat(parts[1]),
                            Float.parseFloat(parts[2]),
                            Float.parseFloat(parts[3])});
                } else if (line.startsWith("usemtl ")) {
                    Integer found = materials.get(line.substring(7).trim());
                    colour = found == null ? 0xFFC0C0C0 : found;
                } else if (line.startsWith("f ")) {
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length < 4) {
                        continue;
                    }
                    int[] vertex = new int[parts.length - 1];
                    int[] normal = new int[parts.length - 1];
                    for (int i = 1; i < parts.length; i++) {
                        String[] indices = parts[i].split("/");
                        vertex[i - 1] = resolve(Integer.parseInt(indices[0]), positions.size());
                        normal[i - 1] = indices.length > 2 && !indices[2].isEmpty()
                                ? resolve(Integer.parseInt(indices[2]), normals.size())
                                : -1;
                    }
                    for (int i = 1; i + 1 < vertex.length; i++) {
                        addTriangle(mesh, positions, normals, colour,
                                vertex[0], normal[0], vertex[i], normal[i], vertex[i + 1], normal[i + 1]);
                    }
                }
            }
        } catch (Exception error) {
            throw new IllegalStateException("Could not read knife model " + name, error);
        }
        return mesh.sort();
    }

    /** OBJ indices are one based and may be negative (relative to the end). */
    private static int resolve(int index, int size) {
        return index > 0 ? index - 1 : size + index;
    }

    private static void addTriangle(KnifeMesh mesh, List<float[]> positions, List<float[]> normals,
                                    int colour, int a, int na, int b, int nb, int c, int nc) {
        float[] pa = positions.get(a);
        float[] pb = positions.get(b);
        float[] pc = positions.get(c);
        // Winding matters: an OBJ face can arrive clockwise, and the baked light
        // would then point the wrong way.
        float[] face = normal(pa, pb, pc);
        float[] na_ = na >= 0 ? normals.get(na) : face;
        float[] nb_ = nb >= 0 ? normals.get(nb) : face;
        float[] nc_ = nc >= 0 ? normals.get(nc) : face;

        int ca = bake(colour, na_);
        int cb = bake(colour, nb_);
        int cc = bake(colour, nc_);
        mesh.quad(point(pa), point(pb), point(pc), point(pc), ca, cb, cc, cc);
    }

    private static org.joml.Vector3f point(float[] values) {
        return new org.joml.Vector3f(values[0], values[1], values[2]);
    }

    private static float[] normal(float[] a, float[] b, float[] c) {
        float ux = b[0] - a[0];
        float uy = b[1] - a[1];
        float uz = b[2] - a[2];
        float vx = c[0] - a[0];
        float vy = c[1] - a[1];
        float vz = c[2] - a[2];
        return normalize(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx);
    }

    private static int bake(int argb, float[] normal) {
        float key = Math.max(0f, dot(normal, KEY));
        float fill = Math.max(0f, dot(normal, FILL));
        float specular = (float) Math.pow(Math.max(0f, dot(normal, HALF)), 26f);
        float light = 0.30f + 0.72f * key + 0.20f * fill;
        int alpha = (argb >>> 24) & 0xFF;
        int red = shade((argb >> 16) & 0xFF, light, specular);
        int green = shade((argb >> 8) & 0xFF, light, specular);
        int blue = shade(argb & 0xFF, light, specular);
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    private static int shade(int channel, float light, float specular) {
        float value = channel * light + 255f * specular * 0.55f;
        return value < 0f ? 0 : (value > 255f ? 255 : Math.round(value));
    }

    private static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static float[] normalize(float x, float y, float z) {
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        if (length < 1e-6f) {
            return new float[]{0f, 0f, 1f};
        }
        return new float[]{x / length, y / length, z / length};
    }

    /** Reads Kd from the MTL next to the OBJ. */
    private static Map<String, Integer> readMaterials(String name) {
        Map<String, Integer> materials = new HashMap<>();
        try (InputStream stream = KnifeObj.class.getResourceAsStream(ROOT + name + ".mtl")) {
            if (stream == null) {
                return materials;
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            String current = null;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("newmtl ")) {
                    current = line.substring(7).trim();
                } else if (line.startsWith("Kd ") && current != null) {
                    String[] parts = line.trim().split("\\s+");
                    int red = channel(parts[1]);
                    int green = channel(parts[2]);
                    int blue = channel(parts[3]);
                    materials.put(current, 0xFF000000 | (red << 16) | (green << 8) | blue);
                }
            }
        } catch (Exception ignored) {
            // A missing MTL only means the default steel colour is used.
        }
        return materials;
    }

    private static int channel(String value) {
        float parsed = Float.parseFloat(value.trim().replace(',', '.'));
        return Math.max(0, Math.min(255, Math.round(parsed * 255f)));
    }

    /** Only here so the class never depends on a locale dependent parse. */
    static float parseFloat(String value) {
        return Float.parseFloat(value.toLowerCase(Locale.ROOT).replace(',', '.'));
    }
}
