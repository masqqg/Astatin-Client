package dev.astatin.knife;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

public final class KnifeRenderer {
    private KnifeRenderer() {
    }

    public static void render(VertexConsumer consumer, PoseStack.Pose pose, KnifeMesh mesh) {
        for (KnifeMesh.Quad quad : mesh.quads()) {
            int argb = quad.argb;
            int alpha = (argb >>> 24) & 0xFF;
            int red = (argb >> 16) & 0xFF;
            int green = (argb >> 8) & 0xFF;
            int blue = argb & 0xFF;
            for (int i = 0; i < 4; i++) {
                consumer.addVertex(pose, quad.x[i], quad.y[i], quad.z[i])
                        .setColor(red, green, blue, alpha);
            }
        }
    }
}
