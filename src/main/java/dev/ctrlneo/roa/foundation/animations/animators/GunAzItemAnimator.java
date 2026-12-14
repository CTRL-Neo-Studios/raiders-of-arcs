package dev.ctrlneo.roa.foundation.animations.animators;

import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.ctrlmotion.api.client.HandFitting;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.client.AdsStateManager;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.ItemCameraMotion;
import dev.ctrlneo.roa.foundation.items.GunItem;
import dev.ctrlneo.roa.foundation.utils.Reference;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.impl.AzItemAnimator;
import mod.azure.azurelib.common.animation.molang.AzMolangQueryContext;
import mod.azure.azurelib.common.animation.pose.AzPoseModifierRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

public class GunAzItemAnimator extends AzItemAnimator {
    private final RigDefinition rig;

    public static RigDefinition defaultRig(String name) {
        return new RigDefinition(Reference.of(name),
                Reference.of("geo/item/weapons/%s.geo.json", name),
                Reference.of("textures/item/weapons/%s.png", name),
                Reference.of("animations/item/weapons/%s.animation.json", name),
                "transform", Map.of("aim", "roa_aim", "camera", "roa_camera",
                        "leftHand", "roa_left_hand", "rightHand", "roa_right_hand"));
    }

    public GunAzItemAnimator(String name) {
        this(defaultRig(name));
    }

    public GunAzItemAnimator(RigDefinition rig) {
        this.rig = rig;
    }

    private GunAnimationLayers<ItemStack> layers;
    public float reloadWeight() {
        return layers == null ? 0 : layers.reloadWeight();
    }

    @Override
    public void registerControllers(AzAnimationControllerContainer<ItemStack> controllers) {
        layers = new GunAnimationLayers<>(this, controllers);
    }

    @Override
    protected void registerPoseModifiers(AzPoseModifierRegistry<ItemStack> modifiers) {
        registerHand(modifiers, "left", -1);
        registerHand(modifiers, "right", 1);
    }

    private void registerHand(AzPoseModifierRegistry<ItemStack> modifiers, String side, int sign) {
        var sockets = rig.sockets();
        String target = sockets.get(side + "Hand");
        if (target == null) return;
        String upper = sockets.get(side + "UpperArm");
        String forearm = sockets.get(side + "Forearm");
        if (upper == null && forearm == null) {
            modifiers.add(side + "Hand", HandFitting.rigid(side + "Arm", target, new Vec3(0, 2, 0)))
                    .defaultWeight(0);
        } else if (upper != null && forearm != null) {
            modifiers.add(side + "Hand", HandFitting.twoBone(upper, forearm, target,
                    new Vec3(0, -6, 0), new Vec3(sign * 10, -4, 4))).defaultWeight(0);
        }
    }

    @Override
    protected void preAnimationSetup(ItemStack stack, double time, float partialTick) {
        super.preAnimationSetup(stack, time, partialTick);
        var view = AzMolangQueryContext.INSTANCE.itemDisplayContext();
        var player = Minecraft.getInstance().player;
        if (view == null || !view.firstPerson() || player == null) return;
        boolean main = player.getMainHandItem().is(stack.getItem())
                && (view == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        float sprintWeight = main ? GunAnimationStateManager.sprintWeight(partialTick) : 0;
        float aimWeight = main ? AdsStateManager.weight(partialTick) : 0;
        double fadeTicks = RoaConfig.CLIENT.actionBlendSeconds.get() * 20;
        layers.pose(stack, sprintWeight, aimWeight, fadeTicks);
        var state = stack.get(RoaDataComponents.GUN_STATE.get());
        var config = stack.get(RoaDataComponents.GUN_RELOAD.get());
        if (state != null && config != null && stack.getItem() instanceof GunItem gun) {
            layers.reload(stack, gun.animatorController, state, config,
                    player.level().getGameTime() + (double) partialTick, fadeTicks);
        } else {
            layers.hideReload();
        }
        if (main) {
            layers.draw(stack, GunAnimationStateManager.drawId(),
                    player.level().getGameTime() - GunAnimationStateManager.drawTick());
        }
    }

    @Override
    public void setCustomAnimations(ItemStack stack, float partialTick) {
        var display = AzMolangQueryContext.INSTANCE.itemDisplayContext();
        // AzureLib applies pose modifiers immediately after this callback.
        double fit = display != null && display.firstPerson() && layers != null
                ? layers.handFitWeight() * RoaConfig.CLIENT.handFitStrength.get() : 0;
        context().poseLayer().setWeight("leftHand", fit);
        context().poseLayer().setWeight("rightHand", fit);
        if (display != null && display.firstPerson()) {
            var model = context().boneCache().getBakedModel();
            String camera = rig.sockets().get("camera");
            if (model != null && camera != null) {
                model.getBone(camera).ifPresent(bone -> ItemCameraMotion.capture(stack, display, bone));
            }
        }
    }

    @Override
    public @NotNull ResourceLocation getAnimationLocation(ItemStack animatable) {
        return rig.animations();
    }
}
