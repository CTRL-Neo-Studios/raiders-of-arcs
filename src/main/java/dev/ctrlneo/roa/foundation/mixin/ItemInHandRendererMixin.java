package dev.ctrlneo.roa.foundation.mixin;

import dev.ctrlneo.roa.foundation.client.AdsStateManager;
import dev.ctrlneo.roa.foundation.items.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private ItemStack mainHandItem;

    // Vanilla applies two look-lag rotations before drawing either hand.
    // Fade those out with ADS, leaving authored camera motion and item kick alone.
    @ModifyArg(method = "renderHandsWithItems", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Quaternionf;)V"), index = 0)
    private Quaternionf roa$fadeLookLag(Quaternionf rotation) {
        if (!(mainHandItem.getItem() instanceof GunItem)) return rotation;
        float weight = AdsStateManager.weight(minecraft.getTimer().getGameTimeDeltaPartialTick(true));
        return weight > 0 ? rotation.slerp(new Quaternionf(), weight) : rotation;
    }
}
