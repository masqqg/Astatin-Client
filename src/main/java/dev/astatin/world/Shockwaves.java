package dev.astatin.world;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.astatin.AstatinClient;
import dev.astatin.modules.Module;
import dev.astatin.modules.Modules;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the shockwave field around the player: a circle that is really a grid
 * of tinted block tops, so it hugs the ground instead of floating like a disc.
 * Jumping sends a brighter ring out through it.
 */
public final class Shockwaves {
    private static final int DEEP = 0x1E63FF;
    private static final int LIGHT = 0x5FB0FF;
    private static final int RING_SEGMENTS = 96;

    private static float time;
    /** 0 while a shock front is travelling outwards, then 1. */
    private static float pulse = 1f;
    private static boolean wasAirborne;

    private static int radius = -1;
    private static int originX;
    private static int originZ;
    private static int originY;
    private static int[] tops = new int[0];
    private static int cacheAge;
    private static int cachedChunkX = Integer.MIN_VALUE;
    private static int cachedChunkZ = Integer.MIN_VALUE;

    private Shockwaves() {
    }

    private static Module module() {
        Modules modules = AstatinClient.modules();
        return modules == null ? null : modules.get("shockwaves");
    }

    public static void tick(Minecraft mc) {
        Module module = module();
        LocalPlayer player = mc.player;
        if (module == null || !module.enabled || player == null || mc.level == null) {
            pulse = 1f;
            wasAirborne = false;
            radius = -1;
            return;
        }
        float dt = 1f / 20f;
        time += dt;

        boolean airborne = !player.onGround() && !player.isInWater();
        if (airborne && !wasAirborne) {
            pulse = 0f;
        }
        wasAirborne = airborne;
        if (pulse < 1f) {
            pulse = Math.min(1f, pulse + dt * 1.6f);
        }

        cacheAge++;
        if (cacheAge > 20
                || (player.getBlockX() >> 4) != cachedChunkX
                || (player.getBlockZ() >> 4) != cachedChunkZ
                || tops.length != (int) Math.ceil(module.number("radius", 6f)) * 2 + 1) {
            rebuild(mc, player, module);
        }
    }

    private static void rebuild(Minecraft mc, LocalPlayer player, Module module) {
        int r = Math.max(1, (int) Math.ceil(module.number("radius", 6f)));
        int size = r * 2 + 1;
        if (radius != r || tops.length != size * size) {
            radius = r;
            tops = new int[size * size];
        }
        originX = player.getBlockX() - r;
        originZ = player.getBlockZ() - r;
        originY = Mth.floor(player.getY());
        cacheAge = 0;
        cachedChunkX = player.getBlockX() >> 4;
        cachedChunkZ = player.getBlockZ() >> 4;

        Level level = mc.level;
        if (level == null) {
            return;
        }
        for (int dz = 0; dz < size; dz++) {
            for (int dx = 0; dx < size; dx++) {
                tops[dz * size + dx] = surfaceY(level, originX + dx, originZ + dz, originY);
            }
        }
    }

    /** Highest exposed block in the column, or {@link Integer#MIN_VALUE}. */
    private static int surfaceY(Level level, int x, int z, int aroundY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = aroundY + 3; y >= aroundY - 7; y--) {
            pos.set(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            if (level.getBlockState(pos.above(1)).isAir()) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    public static void render(WorldRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        Module module = module();
        LocalPlayer player = mc.player;
        if (module == null || !module.enabled || player == null || mc.level == null) {
            return;
        }
        int r = Math.max(1, (int) Math.ceil(module.number("radius", 6f)));
        int size = r * 2 + 1;
        if (tops.length != size * size) {
            return;
        }

        float fieldRadius = module.number("radius", 6f);
        float alpha = module.number("alpha", 0.34f);
        Vec3 camera = mc.gameRenderer.getMainCamera().position();
        VertexConsumer consumer = context.consumers().getBuffer(RenderTypes.debugQuads());
        float front = fieldRadius * pulse;

        for (int dz = 0; dz < size; dz++) {
            for (int dx = 0; dx < size; dx++) {
                int top = tops[dz * size + dx];
                if (top == Integer.MIN_VALUE) {
                    continue;
                }
                int blockX = originX + dx;
                int blockZ = originZ + dz;
                double distance = Math.hypot(blockX + 0.5 - player.getX(), blockZ + 0.5 - player.getZ());
                if (distance > fieldRadius) {
                    continue;
                }
                float ripple = 0.55f + 0.45f * Mth.sin((float) (distance * 1.15) - time * 2.8f);
                float boost = 0f;
                if (pulse < 1f) {
                    float gap = Math.abs((float) distance - front);
                    boost = Math.max(0f, 1f - gap / 1.4f) * (1f - pulse);
                }
                float strength = Mth.clamp(alpha * (0.95f + 0.15f * ripple + 0.9f * boost), 0f, 0.65f);
                if (strength < 0.004f) {
                    continue;
                }
                int rgb = mix(DEEP, LIGHT, Mth.clamp(ripple, 0f, 1f));
                if (boost > 0f) {
                    rgb = mix(rgb, 0xEAF6FF, Mth.clamp(boost, 0f, 1f));
                }
                topFace(consumer, camera, blockX, top + 1, blockZ, rgb, strength);
            }
        }

        if (module.bool("ring", true)) {
            float base = (float) (Mth.floor(player.getY()) + 0.03);
            circle(consumer, camera, player.getX(), base, player.getZ(), fieldRadius - 0.06f,
                    fieldRadius + 0.02f, 0xBFE3FF, alpha * 1.05f);
            if (pulse < 1f) {
                float fade = 1f - pulse;
                circle(consumer, camera, player.getX(), base + 0.01f, player.getZ(),
                        Math.max(0.2f, front - 0.18f), front + 0.10f, 0xEAF6FF, alpha * 1.5f * fade);
            }
        }
    }

    private static int mix(int from, int to, float t) {
        int red = (int) (((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int green = (int) (((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int blue = (int) ((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return (red << 16) | (green << 8) | blue;
    }

    private static void topFace(VertexConsumer consumer, Vec3 camera, int x, int y, int z,
                                int rgb, float alpha) {
        float minX = x + 0.045f;
        float maxX = x + 0.955f;
        float minZ = z + 0.045f;
        float maxZ = z + 0.955f;
        float top = y + 0.035f;
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        vertex(consumer, camera, minX, top, minZ, red, green, blue, alpha);
        vertex(consumer, camera, maxX, top, minZ, red, green, blue, alpha);
        vertex(consumer, camera, maxX, top, maxZ, red, green, blue, alpha);
        vertex(consumer, camera, minX, top, maxZ, red, green, blue, alpha);
    }

    private static void circle(VertexConsumer consumer, Vec3 camera, double centerX, float y, double centerZ,
                               float inner, float outer, int rgb, float alpha) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a0 = Math.PI * 2.0 * i / RING_SEGMENTS;
            double a1 = Math.PI * 2.0 * (i + 1) / RING_SEGMENTS;
            float cos0 = (float) Math.cos(a0);
            float sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1);
            float sin1 = (float) Math.sin(a1);
            vertex(consumer, camera, centerX + inner * cos0, y, centerZ + inner * sin0, red, green, blue, alpha);
            vertex(consumer, camera, centerX + outer * cos0, y, centerZ + outer * sin0, red, green, blue, alpha);
            vertex(consumer, camera, centerX + outer * cos1, y, centerZ + outer * sin1, red, green, blue, alpha);
            vertex(consumer, camera, centerX + inner * cos1, y, centerZ + inner * sin1, red, green, blue, alpha);
        }
    }

    /** World coordinates are handed to the world renderer relative to the camera. */
    private static void vertex(VertexConsumer consumer, Vec3 camera, double x, double y, double z,
                               int red, int green, int blue, float alpha) {
        consumer.addVertex((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z))
                .setColor(red, green, blue, Math.round(Mth.clamp(alpha, 0f, 1f) * 255f));
    }
}
