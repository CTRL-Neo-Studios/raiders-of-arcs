package dev.ctrlneo.roa.foundation.mixin;

import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.items.GunItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerRenderer.class)
public class WeaponTPRenderingMixin {
    @Inject(method = "getArmPose", at = @At("HEAD"), cancellable = true)
    private static void tryItemPose(
            AbstractClientPlayer player, InteractionHand hand, CallbackInfoReturnable<HumanoidModel.ArmPose> cir
    ) {
        var stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof GunItem)) return;
        var state = stack.get(RoaDataComponents.GUN_STATE.get());
        boolean lowered = player.isSprinting() || (state != null && state.isReloading());
        cir.setReturnValue(lowered ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.CROSSBOW_HOLD);
    }
}
