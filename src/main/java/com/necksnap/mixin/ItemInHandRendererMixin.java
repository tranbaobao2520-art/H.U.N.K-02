package com.necksnap.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.necksnap.client.Anim;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reverse grip in first person. The caller pops the pose, so nothing leaks. */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Inject(method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"))
    private void necksnap$firstPersonGrip(LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean leftHand,
                                          PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (context.firstPerson()) Anim.firstPerson(stack, leftHand, pose);
    }
}
