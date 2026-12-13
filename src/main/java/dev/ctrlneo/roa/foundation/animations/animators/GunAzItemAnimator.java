package dev.ctrlneo.roa.foundation.animations.animators;

import dev.ctrlneo.roa.foundation.utils.Reference;
import dev.ctrlneo.roa.foundation.client.ItemCameraMotion;
import mod.azure.azurelib.common.animation.controller.AzAnimationController;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.impl.AzItemAnimator;
import mod.azure.azurelib.common.animation.molang.AzMolangQueryContext;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

public class GunAzItemAnimator extends AzItemAnimator {
    private final ResourceLocation ANIMATIONS;

    public GunAzItemAnimator(String name) {
        super();
        ANIMATIONS = Reference.of("animations/item/weapons/%s.animation.json", name);
    }

    @Override
    public void registerControllers(AzAnimationControllerContainer<ItemStack> animationControllerContainer) {
        animationControllerContainer.add(
                AzAnimationController.builder(this, "base_controller")
                        .setTransitionLength(0)
                        .build());
    }

    @Override
    public void setCustomAnimations(ItemStack stack, float partialTick) {
        var display = AzMolangQueryContext.INSTANCE.itemDisplayContext();
        if (display != null && display.firstPerson()) {
            var model = context().boneCache().getBakedModel();
            if (model != null) {
                model.getBone("roa_camera").ifPresent(bone -> ItemCameraMotion.capture(stack, display, bone));
            }
        }
    }

    @Override
    public @NotNull ResourceLocation getAnimationLocation(ItemStack animatable) {
        return ANIMATIONS;
    }
}
