package dev.ctrlneo.roa.foundation.animations.animators;

import dev.ctrlneo.ctrlmotion.api.MarkerTimeline;
import dev.ctrlneo.ctrlmotion.api.MotionDiagnostics;
import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.ctrlmotion.api.SocketTransform;
import dev.ctrlneo.ctrlmotion.api.client.AnimatedSockets;
import dev.ctrlneo.ctrlmotion.api.client.CameraTrack;
import dev.ctrlneo.ctrlmotion.api.client.FrameAnimationTimer;
import dev.ctrlneo.ctrlmotion.api.client.HandFitting;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.RoaRigProfiles;
import dev.ctrlneo.roa.foundation.items.GunItem;
import mod.azure.azurelib.common.animation.AzAnimationTimer;
import mod.azure.azurelib.common.animation.AzAnimatorConfig;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.impl.AzItemAnimator;
import mod.azure.azurelib.common.animation.molang.AzMolangQueryContext;
import mod.azure.azurelib.common.animation.pose.AzPoseModifierRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;

public class GunAzItemAnimator extends AzItemAnimator {
    private final RigProfile profile;
    private final RigDefinition rig;

    public static RigDefinition defaultRig(String name) {
        return RoaRigProfiles.definition(name);
    }

    public GunAzItemAnimator(String name) {
        this(RoaRigProfiles.handle(name).get());
    }

    public GunAzItemAnimator(RigDefinition rig) {
        this(RoaRigProfiles.defaults(rig));
    }

    public GunAzItemAnimator(RigProfile profile) {
        this.profile = profile;
        this.rig = profile.rig();
    }

    public RigProfile profile() {
        return profile;
    }

    private MotionFrame.Time sampled;

    @Override
    public AzAnimationTimer createAzAnimationTimer(AzAnimatorConfig config) {
        return new FrameAnimationTimer(config);
    }

    public void markSampled(MotionFrame.Time time) { sampled = time; }
    public boolean sampledAt(MotionFrame.Time time) { return sampled == time; }

    public MotionFrame.Rotation camera(float strength) {
        String camera = rig.sockets().get("camera");
        var model = context().boneCache().getBakedModel();
        return CameraTrack.sample(camera == null ? null : model.getBoneOrNull(camera), strength);
    }

    public List<MotionDiagnostics.Layer> inspect(ItemStack stack) {
        return layers == null ? List.of() : layers.inspect(stack, profile);
    }

    public void inspectFades(List<MotionDiagnostics.Blend> out) {
        if (layers != null) layers.inspectFades(out);
    }

    public Map<String, SocketTransform> sockets() {
        return AnimatedSockets.sample(context().boneCache().getBakedModel(), rig);
    }

    public List<MarkerTimeline.Hit> markers(MarkerTimeline timeline) {
        return timeline.sample(profile, layers == null || profile.markers().isEmpty() ? List.of() : layers.playheads());
    }

    private GunAnimationLayers<ItemStack> layers;
    public float reloadWeight() {
        return layers == null ? 0 : layers.reloadWeight();
    }

    @Override
    public void registerControllers(AzAnimationControllerContainer<ItemStack> controllers) {
        layers = new GunAnimationLayers<>(this, controllers, profile);
    }

    @Override
    protected void registerPoseModifiers(AzPoseModifierRegistry<ItemStack> modifiers) {
        profile.hands().forEach((side, hand) -> modifiers.add(side + "Hand", hand.forearm() == null
                ? HandFitting.rigid(hand.arm(), hand.target(), hand.wrist())
                : HandFitting.twoBone(hand.arm(), hand.forearm(), hand.target(), hand.wrist(), hand.pole()))
                .defaultWeight(0));
    }

    @Override
    protected void preAnimationSetup(ItemStack stack, double time, float partialTick) {
        super.preAnimationSetup(stack, time, partialTick);
        var view = AzMolangQueryContext.INSTANCE.itemDisplayContext();
        var player = Minecraft.getInstance().player;
        if (view == null || !view.firstPerson() || player == null) return;
        var main = GunAnimationStateManager.mainView(stack, view);
        float sprintWeight = main == null ? 0 : main.state().sprintWeight(partialTick);
        float aimWeight = main == null ? 0 : main.state().aimWeight(partialTick);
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
        if (main != null) layers.oneShots(stack, main.state().events(), (double) player.tickCount + partialTick);
    }

    @Override
    public void setCustomAnimations(ItemStack stack, float partialTick) {
        var display = AzMolangQueryContext.INSTANCE.itemDisplayContext();
        // AzureLib applies pose modifiers immediately after this callback.
        double fit = display != null && display.firstPerson() && layers != null
                ? layers.handFitWeight() * RoaConfig.CLIENT.handFitStrength.get() : 0;
        profile.hands().forEach((side, hand) ->
                context().poseLayer().setWeight(side + "Hand", fit * hand.strength()));
    }

    @Override
    public @NotNull ResourceLocation getAnimationLocation(ItemStack animatable) {
        return rig.animations();
    }
}
