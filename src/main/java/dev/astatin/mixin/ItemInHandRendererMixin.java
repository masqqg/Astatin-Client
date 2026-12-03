package dev.astatin.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.astatin.knife.SwordModels;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public class ItemInHandRendererMixin {
    @Inject(method = "renderItem", at = @At("HEAD"), cancellable = true)
    private void astatin$knifeModel(LivingEntity entity, ItemStack stack, ItemDisplayContext context,
                                    PoseStack poseStack, SubmitNodeCollector collector, int light,
                                    CallbackInfo ci) {
        if (SwordModels.render(entity, stack, context, poseStack, collector)) {
            ci.cancel();
        }
    }
}
