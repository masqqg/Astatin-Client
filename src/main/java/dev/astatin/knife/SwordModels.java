package dev.astatin.knife;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.astatin.AstatinClient;
import dev.astatin.animation.Ease;
import dev.astatin.modules.Module;
import dev.astatin.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Replaces the first person sword with one of the knife models and animates it.
 *
 * <p>The pose handed to us already sits at the hand (vanilla applies the arm
 * transform before asking for the item), so the model is built in that space and
 * only the hold, the idle sway and the slash are added here.
 */
public final class SwordModels {
    /** Knife lag, in degrees, driven by how fast the camera turns. */
    private static float swayYaw;
    private static float swayPitch;
    private static float swayYawVelocity;
    private static float swayPitchVelocity;
    private static float walkPhase;
    private static float walkSpeed;
    private static float lastYaw;
    private static float lastPitch;
    private static boolean hasLook;

    private SwordModels() {
    }

    private static Module module() {
        Modules modules = AstatinClient.modules();
        return modules == null ? null : modules.get("swords");
    }

    public static boolean enabled() {
        Module module = module();
        return module != null && module.enabled;
    }

    /** @return true when the vanilla first person item render was replaced. */
    public static boolean render(LivingEntity entity, ItemStack stack, ItemDisplayContext context,
                                 PoseStack pose, SubmitNodeCollector collector) {
        if (!(entity instanceof LocalPlayer player)) {
            return false;
        }
        if (context != ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                && context != ItemDisplayContext.FIRST_PERSON_LEFT_HAND) {
            return false;
        }
        Module module = module();
        if (module == null || !module.enabled) {
            return false;
        }
        if (!stack.is(ItemTags.SWORDS)) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        float dt = Mth.clamp(mc.getDeltaTracker().getRealtimeDeltaTicks() / 20f, 0.001f, 0.05f);
        boolean left = context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        float swing = Mth.clamp(player.getAttackAnim(partial), 0f, 1f);
        boolean animated = module.bool("swing", true);
        KnifeModel model = KnifeModel.byIndex(module.choice("model", 0));
        // Each model gets its own hold: the butterfly is longer, so it sits
        // smaller and further left to keep the whole knife in frame.
        boolean butterfly = model == KnifeModel.BUTTERFLY;
        float yaw = butterfly ? -80f : -84f;
        float pitch = butterfly ? -22f : -30f;
        float roll = butterfly ? -26f : -40f;
        float offsetX = butterfly ? -0.20f : -0.14f;
        float offsetY = butterfly ? 0.24f : 0.16f;
        float scale = (butterfly ? 0.85f : 0.80f) * module.number("scale", 1f);

        updateSway(player, dt, module.bool("sway", true));
        updateWalk(player, dt);

        float time = player.tickCount + partial;
        float breath = Mth.sin(time * 0.13f);
        float bob = Mth.sin(walkPhase) * walkSpeed;

        pose.pushPose();
        if (left) {
            pose.scale(-1f, 1f, 1f);
        }
        pose.translate(offsetX, offsetY + breath * 0.006f + bob * 0.014f,
                0.02f + bob * 0.010f);
        pose.mulPose(Axis.YP.rotationDegrees(yaw + swayYaw + bob * 4f));
        pose.mulPose(Axis.XP.rotationDegrees(pitch + swayPitch + breath * 2.2f));
        pose.mulPose(Axis.ZP.rotationDegrees(left ? -roll : roll));

        if (animated && swing > 0.0005f) {
            float lift = Ease.outCubic(Math.min(1f, swing / 0.30f));
            float sweep = Ease.inOutCubic(clamp01((swing - 0.16f) / 0.54f));
            float settle = Ease.outCubic(clamp01((swing - 0.64f) / 0.36f));
            float arc = sweep - settle;
            pose.mulPose(Axis.ZP.rotationDegrees(-26f * lift + 96f * arc));
            pose.mulPose(Axis.XP.rotationDegrees(18f * lift - 42f * arc));
            pose.mulPose(Axis.YP.rotationDegrees(-14f * lift + 30f * arc));
            pose.translate(-0.04f * arc, 0.03f * lift - 0.03f * arc, 0.04f * arc);
        }

        pose.scale(scale, scale, scale);
        pose.translate(0f, 0f, -0.02f);

        collector.submitCustomGeometry(pose, RenderTypes.debugQuads(),
                (submitted, consumer) -> KnifeRenderer.render(consumer, submitted, KnifeMeshes.get(model)));
        pose.popPose();
        return true;
    }

    private static void updateSway(LocalPlayer player, float dt, boolean enabled) {
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        float deltaYaw = hasLook ? Mth.wrapDegrees(yaw - lastYaw) : 0f;
        float deltaPitch = hasLook ? pitch - lastPitch : 0f;
        lastYaw = yaw;
        lastPitch = pitch;
        hasLook = true;

        if (!enabled) {
            swayYaw = 0f;
            swayPitch = 0f;
            swayYawVelocity = 0f;
            swayPitchVelocity = 0f;
            return;
        }

        // The knife trails the camera for a frame or two, then springs back.
        swayYawVelocity -= Mth.clamp(deltaYaw, -45f, 45f) * 9f;
        swayPitchVelocity -= Mth.clamp(deltaPitch, -45f, 45f) * 7f;
        swayYawVelocity += (-swayYaw * 130f - swayYawVelocity * 17f) * dt;
        swayPitchVelocity += (-swayPitch * 130f - swayPitchVelocity * 17f) * dt;
        swayYaw = Mth.clamp(swayYaw + swayYawVelocity * dt, -7f, 7f);
        swayPitch = Mth.clamp(swayPitch + swayPitchVelocity * dt, -7f, 7f);
    }

    private static void updateWalk(LocalPlayer player, float dt) {
        Vec3 motion = player.getDeltaMovement();
        double horizontal = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        walkSpeed = (float) Mth.clamp(horizontal * 2.6, 0.0, 1.0);
        if (walkSpeed > 0.02f) {
            walkPhase += dt * (6.5f + 7f * walkSpeed);
            if (walkPhase > 4096f) {
                walkPhase = 0f;
            }
        }
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : (value > 1f ? 1f : value);
    }
}
