package dev.ctrlneo.roa.foundation.animations.animators;

import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.client.AdsStateManager;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.ItemCameraMotion;
import dev.ctrlneo.roa.foundation.utils.Reference;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.impl.AzItemAnimator;
import mod.azure.azurelib.common.animation.molang.AzMolangQueryContext;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

public class GunAzItemAnimator extends AzItemAnimator {
    private final ResourceLocation ANIMATIONS;

    public GunAzItemAnimator(String name) {
        super();
        ANIMATIONS = Reference.of("animations/item/weapons/%s.animation.json", name);
    }

    private GunAnimationLayers<ItemStack> layers;

    @Override
    public void registerControllers(AzAnimationControllerContainer<ItemStack> controllers) {
        layers = new GunAnimationLayers<>(this, controllers);
    }

    @Override
    protected void preAnimationSetup(ItemStack stack, double time, float partialTick) {
        super.preAnimationSetup(stack, time, partialTick);
        var query = AzMolangQueryContext.INSTANCE;
        var view = query.itemDisplayContext();
        var player = Minecraft.getInstance().player;
        var holder = query.itemHolder();
        boolean first = view != null && view.firstPerson();
        boolean main = player != null && player.getMainHandItem().is(stack.getItem())
                && (first ? (view == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)
                    == (player.getMainArm() == HumanoidArm.RIGHT) : holder == player);
        boolean running = holder != null && holder.isSprinting() && holder.onGround();
        float sprintWeight = main ? GunAnimationStateManager.sprintWeight(partialTick) : running ? 1 : 0;
        float aimWeight = main ? AdsStateManager.weight(partialTick)
                : holder != null && stack.has(RoaDataComponents.AIMING.get()) ? 1 : 0;

        layers.pose(stack, sprintWeight, aimWeight);
        if (main) {
            layers.draw(stack, GunAnimationStateManager.drawId(),
                    player.level().getGameTime() - GunAnimationStateManager.drawTick());
        }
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
