package dev.astatin.knife;

/**
 * Holds the two knife meshes. The geometry is modelled in Blender
 * ({@code tools/model/build_knives.py}) and shipped as OBJ + MTL under
 * {@code assets/astatin/models/knife}; {@link KnifeObj} bakes the lighting into
 * the vertex colours, so the models read as beveled metal in game.
 */
public final class KnifeMeshes {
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
        if (karambit == null) {
            karambit = KnifeObj.load("karambit");
        }
        return karambit;
    }

    public static synchronized KnifeMesh butterfly() {
        if (butterfly == null) {
            butterfly = KnifeObj.load("butterfly");
        }
        return butterfly;
    }
}
