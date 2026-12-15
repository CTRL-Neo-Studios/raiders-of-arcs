package dev.ctrlneo.roa.foundation.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.items.GunItem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@OnlyIn(Dist.CLIENT)
@Mixin(GameRenderer.class)
public class GameRendererMixin {

    @Shadow @Final private Minecraft minecraft;

    /**
     * Smoothly modify FOV for ADS using partial ticks for silky smooth transitions
     */
    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private double modifyFovForADS(double originalFov, Camera camera, float partialTicks, boolean useFovSetting) {
        if (!minecraft.options.getCameraType().isFirstPerson() || !(camera.getEntity() instanceof Player player)
                || player != minecraft.player) {
            return originalFov;
        }

        var frame = GunAnimationStateManager.frame();
        return frame == null ? originalFov : originalFov * frame.fovScale();
    }

    @WrapWithCondition(
            method = "renderItemInHand",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"
            )
    )
    private boolean disableVanillaBobForGuns(GameRenderer instance, PoseStack poseStack, float tickDelta) {
        if (minecraft.player == null) {
            return true;
        }

        ItemStack mainHandStack = minecraft.player.getMainHandItem();
        if (!(mainHandStack.getItem() instanceof GunItem)) {
            return true;
        }

        roa$gunBobView(poseStack, tickDelta);
        return false;
    }

    @WrapWithCondition(
            method = "renderItemInHand",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;bobHurt(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"
            )
    )
    private boolean disableHurtBobForGuns(GameRenderer instance, PoseStack poseStack, float tickDelta) {
        if (minecraft.player == null) {
            return true;
        }

        ItemStack mainHandStack = minecraft.player.getMainHandItem();
        if (!(mainHandStack.getItem() instanceof GunItem)) {
            return true;
        }

        var frame = GunAnimationStateManager.frame();
        return frame == null || frame.pose().aim() <= 0;
    }

    @Unique
    private void roa$gunBobView(PoseStack poseStack, float tickDelta) {
        if (!(minecraft.getCameraEntity() instanceof Player player)) {
            return;
        }

        float walkDistance = player.walkDist - player.walkDistO;
        float walkSpeed = -(player.walkDist + walkDistance * tickDelta);
        float bob = Mth.lerp(tickDelta, player.oBob, player.bob);

        var frame = GunAnimationStateManager.frame();
        float bobIntensity = frame == null ? .25f : .25f * (1 - frame.pose().aim()) * (1 - frame.pose().sprint());

        poseStack.translate(
                Mth.sin(walkSpeed * (float) Math.PI) * bob * 0.5f * bobIntensity,
                -Math.abs(Mth.cos(walkSpeed * (float) Math.PI) * bob) * bobIntensity,
                0.0f
        );

        poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.sin(walkSpeed * (float) Math.PI) * bob * 3.0f * bobIntensity));
        poseStack.mulPose(Axis.XP.rotationDegrees(Math.abs(Mth.cos(walkSpeed * (float) Math.PI - 0.2f) * bob) * 5.0f * bobIntensity));
    }
}
