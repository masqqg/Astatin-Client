package dev.astatin.knife;

/**
 * Bakes the two knife models. Everything is procedural geometry, so the models
 * ship inside the jar without a single texture or model json.
 *
 * <p>Model space: origin at the grip, +Z runs down the blade, +Y is the spine
 * side and the blade thickness sits on the X axis.
 */
public final class KnifeMeshes {
    // Karambit materials: matte black handle, brushed steel talon.
    private static final int HANDLE = 0xFF1A1C21;
    private static final int HANDLE_EDGE = 0xFF2C3038;
    private static final int BLADE = 0xFFCBD4DE;
    private static final int BLADE_EDGE = 0xFF8B95A2;
    private static final int SPINE = 0xFFE8EFF6;
    private static final int STEEL = 0xFFA6AFB8;

    // Butterfly materials: dark handles with the green inlay from the reference.
    private static final int BUTTERFLY_HANDLE = 0xFF14161A;
    private static final int BUTTERFLY_EDGE = 0xFF23272E;
    private static final int GREEN = 0xFF2FBF7B;
    private static final int GREEN_EDGE = 0xFF1B7C4F;
    private static final int GREEN_LIGHT = 0xFF7BE8B4;

    private static KnifeMesh karambit;
    private static KnifeMesh butterfly;

    private KnifeMeshes() {
    }

    public static KnifeMesh get(int index) {
        return get(KnifeModel.byIndex(index));
    }

    public static KnifeMesh get(KnifeModel model) {
        return switch (model) {
            case KARAMBIT -> karambit();
            case BUTTERFLY -> butterfly();
        };
    }

    public static synchronized KnifeMesh karambit() {
        if (karambit != null) {
            return karambit;
        }
        KnifeMesh mesh = new KnifeMesh();

        // Handle: a bar that sweeps back and down towards the finger ring.
        float[][] grip = {
                {0.06f, 0.012f},
                {0.00f, -0.012f},
                {-0.07f, -0.042f},
                {-0.14f, -0.092f},
                {-0.19f, -0.162f},
                {-0.22f, -0.242f},
                {-0.232f, -0.288f}
        };
        mesh.bar(grip, 0.048f, 0.030f, HANDLE, HANDLE_EDGE);

        // Finger ring at the butt of the handle.
        mesh.ring(-0.278f, -0.352f, 0.088f, 0.055f, 0.030f, HANDLE, HANDLE_EDGE, 18);

        // Blade: a crescent talon that hooks up towards the tip.
        float[][] blade = {
                {0.040f, -0.030f},
                {0.140f, -0.055f},
                {0.245f, -0.045f},
                {0.335f, 0.005f},
                {0.395f, 0.085f},
                {0.415f, 0.190f},
                {0.395f, 0.300f},
                {0.355f, 0.275f},
                {0.325f, 0.165f},
                {0.275f, 0.075f},
                {0.185f, 0.020f},
                {0.075f, 0.008f}
        };
        mesh.extrude(blade, 0.0135f, BLADE, BLADE_EDGE);

        // Bright spine ridge along the back of the blade.
        float[][] spine = {
                {0.060f, 0.022f},
                {0.160f, 0.032f},
                {0.260f, 0.086f},
                {0.340f, 0.190f},
                {0.388f, 0.288f}
        };
        mesh.bar(spine, 0.008f, 0.0165f, SPINE, BLADE_EDGE);

        // Pivot screw where the blade meets the handle.
        mesh.disc(0.030f, 0.006f, 0.022f, 0.034f, STEEL, BLADE_EDGE, 10);

        karambit = mesh.sort();
        return karambit;
    }

    public static synchronized KnifeMesh butterfly() {
        if (butterfly != null) {
            return butterfly;
        }
        KnifeMesh mesh = new KnifeMesh();

        // Long green blade.
        float[][] blade = {
                {0.030f, 0.035f},
                {0.160f, 0.050f},
                {0.320f, 0.058f},
                {0.470f, 0.052f},
                {0.580f, 0.035f},
                {0.625f, 0.012f},
                {0.600f, -0.012f},
                {0.470f, -0.028f},
                {0.300f, -0.030f},
                {0.150f, -0.024f},
                {0.040f, -0.012f}
        };
        mesh.extrude(blade, 0.011f, GREEN, GREEN_EDGE);

        // Lighter grind line running along the spine.
        float[][] grind = {
                {0.055f, 0.045f},
                {0.200f, 0.055f},
                {0.400f, 0.056f},
                {0.550f, 0.040f}
        };
        mesh.bar(grind, 0.007f, 0.0125f, GREEN_LIGHT, GREEN_EDGE);

        // Two handles rotated around the pivot, the classic open butterfly V.
        float[][] handle = {
                {0.030f, 0.000f},
                {-0.050f, -0.010f},
                {-0.150f, -0.035f},
                {-0.240f, -0.075f},
                {-0.300f, -0.120f}
        };
        float[][] inlay = {
                {0.000f, -0.004f},
                {-0.080f, -0.020f},
                {-0.160f, -0.045f},
                {-0.245f, -0.088f}
        };
        for (float angle : new float[]{36f, -36f}) {
            mesh.bar(KnifeMesh.rotated(handle, angle), 0.058f, 0.026f,
                    BUTTERFLY_HANDLE, BUTTERFLY_EDGE);
            mesh.bar(KnifeMesh.rotated(inlay, angle), 0.022f, 0.0285f, GREEN, GREEN_EDGE);
        }

        // Pivot screws: one at the hinge, one at each handle butt.
        mesh.disc(0.010f, 0.000f, 0.030f, 0.042f, STEEL, BUTTERFLY_EDGE, 12);
        float[][] butt = {
                {-0.300f, -0.120f},
                {-0.298f, 0.112f}
        };
        mesh.disc(butt[0][0], butt[0][1], 0.016f, 0.033f, STEEL, BUTTERFLY_EDGE, 8);
        mesh.disc(butt[1][0], butt[1][1], 0.016f, 0.033f, STEEL, BUTTERFLY_EDGE, 8);

        butterfly = mesh.sort();
        return butterfly;
    }
}
