package dev.ctrlneo.roa.foundation.animations.animators;

import com.google.gson.GsonBuilder;
import dev.ctrlneo.roa.foundation.client.AdsStateManager;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.animations.controller.guns.KettleGunAnimatorController;
import mod.azure.azurelib.common.animation.*;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.dispatch.AzDispatchSide;
import mod.azure.azurelib.common.animation.dispatch.command.sequence.AzSequence;
import mod.azure.azurelib.common.animation.parse.*;
import mod.azure.azurelib.common.animation.primitive.*;
import mod.azure.azurelib.common.model.*;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Uses a deterministic animation clock and the real resources from processResources. */
public final class AnimationPlaybackCheck extends AzAnimator<String, String> {
    private double tick;
    private AzBakedAnimations data;
    private GunAnimationLayers<String> layers;

    @Override
    public AzAnimationTimer createAzAnimationTimer(AzAnimatorConfig config) {
        return new AzAnimationTimer(config) {
            public void tick() {}
            public double getAnimTime() { return AnimationPlaybackCheck.this.tick; }
        };
    }

    @Override
    public void registerControllers(AzAnimationControllerContainer<String> controllers) {
        layers = new GunAnimationLayers<>(this, controllers);
    }

    @Override public ResourceLocation getAnimationLocation(String item) { return null; }
    @Override public AzBakedAnimation getAnimation(String item, String clip) { return data.getAnimation(clip); }
    @Override protected void preAnimationSetup(String item, double time, float partialTick) {}

    public static void main(String[] args) throws Exception {
        AdsStateManager.setTransitionSpeed(.2f);
        AdsStateManager.setAiming(true);
        for (int i = 0; i < 2; i++) {
            AdsStateManager.updateAdsProgress();
            GunAnimationStateManager.tick(true);
        }
        near(AdsStateManager.weight(1), .5);
        near(GunAnimationStateManager.sprintWeight(1), .5);
        AdsStateManager.setAiming(false);
        AdsStateManager.updateAdsProgress();
        GunAnimationStateManager.tick(false);
        near(AdsStateManager.weight(0), .5);
        near(AdsStateManager.weight(1), .15625);
        near(GunAnimationStateManager.sprintWeight(1), .15625);
        new AnimationPlaybackCheck().checkKettle();
    }

    private static void near(double actual, double expected) {
        if (Math.abs(actual - expected) > .001 || !Double.isFinite(actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    private void checkKettle() throws Exception {
        var gson = new GsonBuilder()
                .registerTypeAdapter(AzBakedAnimations.class, new AzBakedAnimationsAdapter())
                .registerTypeAdapter(AzKeyframes.class, new AzKeyframesAdapter()).create();
        var stream = getClass().getResourceAsStream("/assets/roa/animations/item/weapons/kettle.animation.json");
        try (var reader = new InputStreamReader(Objects.requireNonNull(stream), StandardCharsets.UTF_8)) {
            data = gson.fromJson(reader, AzBakedAnimations.class);
        }
        for (var clip : data.animations().values()) {
            for (var bone : clip.boneAnimations()) {
                for (var channel : List.of(bone.rotationKeyframes(), bone.positionKeyframes(), bone.scaleKeyframes())) {
                    for (var axis : List.of(channel.xKeyframes(), channel.yKeyframes(), channel.zKeyframes())) {
                        for (var key : axis) {
                            if (!(key.length() >= 0)) throw new AssertionError("Out of order keys on " + bone.boneName());
                        }
                    }
                }
            }
        }

        var profile = new KettleGunAnimatorController();
        near(data.getAnimation("weapon.reload").length(), profile.getReloadState().getDurationTicks());

        // Constant, distinct rotations make blend checks independent of artist edits.
        data = gson.fromJson("""
                {"animations":{
                  "weapon.idle":{"animation_length":1,"bones":{"root":{"rotation":[0,0,0]}}},
                  "weapon.sprinting":{"animation_length":1,"bones":{"root":{"rotation":[0,0,-20]}}},
                  "weapon.aim":{"animation_length":1,"bones":{"root":{"rotation":[0,0,40]}}},
                  "weapon.reload":{"animation_length":1,"bones":{"root":{"rotation":[0,0,70]}}},
                  "weapon.reload.out":{"animation_length":0.2,"bones":{"root":{"rotation":[0,0,10]}}}
                }}
                """, AzBakedAnimations.class);
        var context = getOrCreateContext("item", "item");
        var bones = new ArrayList<AzBone>();
        data.animations().values().stream().flatMap(clip -> java.util.Arrays.stream(clip.boneAnimations()))
                .map(bone -> bone.boneName()).distinct().forEach(name -> {
                    var bone = new AzBone(new AzBoneMetadata(false, 0., false, name, null, false));
                    bone.saveInitialSnapshot();
                    bones.add(bone);
                });
        context.boneCache().setActiveModel(new AzBakedModel(bones));
        var controllers = getAnimationControllerContainer();
        registerControllers(controllers);
        var action = controllers.getOrNull("base_controller");
        var body = context.boneCache().getBakedModel().getBoneOrNull("root");
        for (int i = 0; i <= 180; i++) {
            tick = i * .25;
            layers.pose("item", i < 10 || i >= 75 ? 1 : 0, i < 10 || i >= 75 ? 0 : i < 20 ? .5f : 1);
            if (i == 40) {
                action.run(AzDispatchSide.SERVER, AzSequence.create()
                        .then("weapon.reload", profile.getReloadState().getPlayBehavior()).toAnimationSequence());
            }
            if (i == 132) {
                action.run(AzDispatchSide.SERVER, AzSequence.create()
                        .then("weapon.reload.out", profile.getReloadOutState().getPlayBehavior()).toAnimationSequence());
            }
            animate("item", 0f);
            double roll = Math.toDegrees(body.getRotZ());
            if (i == 5 || i == 180) near(roll, -20);
            if (i == 15) near(roll, 20);
            if (i == 25) near(roll, 40);
            if (i == 80 || i == 130) near(roll, 70);
            if (i == 140) near(roll, 10);
        }
    }
}
