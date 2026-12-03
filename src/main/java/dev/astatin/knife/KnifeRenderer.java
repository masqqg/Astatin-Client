package dev.astatin.knife;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

public final class KnifeRenderer {
    private KnifeRenderer() {
    }

    public static void render(VertexConsumer consumer, PoseStack.Pose pose, KnifeMesh mesh) {
        for (KnifeMesh.Quad quad : mesh.quads()) {
            for (int i = 0; i < 4; i++) {
                int argb = quad.colour[i];
                consumer.addVertex(pose, quad.x[i], quad.y[i], quad.z[i])
                        .setColor((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF,
                                (argb >>> 24) & 0xFF);
            }
        }
    }
}
