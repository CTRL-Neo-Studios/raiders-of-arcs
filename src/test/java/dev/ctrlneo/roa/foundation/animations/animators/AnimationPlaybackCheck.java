package dev.ctrlneo.roa.foundation.animations.animators;

import com.google.gson.Gson;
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
            GunAnimationStateManager.tick(true, .2);
        }
        float atTurn = AdsStateManager.weight(1);
        float before = AdsStateManager.weight(.999f);
        near(GunAnimationStateManager.sprintWeight(1), atTurn);
        AdsStateManager.setAiming(false);
        AdsStateManager.updateAdsProgress();
        GunAnimationStateManager.tick(false, .2);
        near(AdsStateManager.weight(0), atTurn);
        near(AdsStateManager.weight(.001f) - atTurn, atTurn - before);
        near(AdsStateManager.weight(1), GunAnimationStateManager.sprintWeight(1));
        if (AdsStateManager.weight(1) >= atTurn) throw new AssertionError("No reversal");
        var gson = new GsonBuilder()
                .registerTypeAdapter(AzBakedAnimations.class, new AzBakedAnimationsAdapter())
                .registerTypeAdapter(AzKeyframes.class, new AzKeyframesAdapter()).create();
        new AnimationPlaybackCheck().checkRig(gson, "kettle");
        new AnimationPlaybackCheck().checkRig(gson, "rattler");
        new AnimationPlaybackCheck().checkLayers(gson);
    }

    private static void near(double actual, double expected) {
        if (Math.abs(actual - expected) > .001 || !Double.isFinite(actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    private void checkRig(Gson gson, String name) throws Exception {
        var rig = GunAzItemAnimator.defaultRig(name);
        for (var asset : List.of(rig.geometry(), rig.texture(), rig.animations())) {
            var path = "/assets/" + asset.getNamespace() + "/" + asset.getPath();
            Objects.requireNonNull(getClass().getResource(path), path);
        }
        var stream = getClass().getResourceAsStream("/assets/" + rig.animations().getNamespace() + "/" + rig.animations().getPath());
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

        for (var clip : List.of("weapon.idle", "weapon.aim", "weapon.fire", "weapon.aim_fire"))
            Objects.requireNonNull(data.getAnimation(clip), name + " missing " + clip);
        boolean kettle = name.equals("kettle");
        if (kettle) {
            var profile = new KettleGunAnimatorController();
            near(data.getAnimation("weapon.reload").length(), profile.getReloadState().getDurationTicks());
        }
        var bones = attachModel();
        var controllers = getAnimationControllerContainer();
        var action = controllers.getOrNull("base_controller");
        // Record the exact local transforms for comparisons across builds. A new
        // artist export may change this fingerprint without breaking playback.
        var digest = java.security.MessageDigest.getInstance("SHA-256");
        var frame = java.nio.ByteBuffer.allocate(9 * Float.BYTES);
        for (int i = 0; i <= 640; i++) {
            tick = i * .25;
            float sprint = i >= 32 && i < 80 ? 1 : 0;
            float aim = i >= 70 && i < 100 ? (i - 70) / 30f : i >= 100 && i < 115 ? 1 : 0;
            layers.pose("item", sprint, aim, true, 2);
            layers.draw("item", 1, (long) tick);
            if (i == 103 || i == 620)
                controllers.getOrNull("fire_controller").run(AzDispatchSide.SERVER,
                        AzSequence.create().play(i == 103 ? "weapon.aim_fire" : "weapon.fire").toAnimationSequence());
            if (kettle && (i == 116 || i == 132 || i == 612)) {
                var profile = new KettleGunAnimatorController();
                var phase = i == 116 ? profile.getReloadInState() :
                        i == 132 ? profile.getReloadState() : profile.getReloadOutState();
                String clip = phase.getAnimationName();
                Objects.requireNonNull(data.getAnimation(clip), clip);
                action.run(AzDispatchSide.SERVER, AzSequence.create().then(clip, phase.getPlayBehavior()).toAnimationSequence());
            }
            animate("item", 0);
            for (var bone : bones) {
                frame.clear();
                frame.putFloat(bone.getPosX()).putFloat(bone.getPosY()).putFloat(bone.getPosZ());
                frame.putFloat(bone.getRotX()).putFloat(bone.getRotY()).putFloat(bone.getRotZ());
                frame.putFloat(bone.getScaleX()).putFloat(bone.getScaleY()).putFloat(bone.getScaleZ());
                frame.flip();
                while (frame.hasRemaining())
                    if (!Float.isFinite(frame.getFloat())) throw new AssertionError(name + " at " + tick);
                digest.update(frame.array());
            }
        }
        System.out.println(name + " playback " + java.util.HexFormat.of().formatHex(digest.digest()));
    }

    private List<AzBone> attachModel() {
        var context = getOrCreateContext("item", "item");
        var bones = new ArrayList<AzBone>();
        data.animations().values().stream().flatMap(clip -> java.util.Arrays.stream(clip.boneAnimations()))
                .map(bone -> bone.boneName()).distinct().sorted().forEach(name -> {
                    var bone = new AzBone(new AzBoneMetadata(false, 0., false, name, null, false));
                    bone.saveInitialSnapshot();
                    bones.add(bone);
                });
        context.boneCache().setActiveModel(new AzBakedModel(bones));
        var controllers = getAnimationControllerContainer();
        registerControllers(controllers);
        return bones.stream().map(bone -> context.boneCache().getBakedModel().getBoneOrNull(bone.getName())).toList();
    }

    private void checkLayers(Gson gson) {
        var profile = new KettleGunAnimatorController();
        // Constant, distinct rotations make blend checks independent of artist edits.
        data = gson.fromJson("""
                {"animations":{
                  "weapon.idle":{"animation_length":1,"bones":{"root":{"rotation":[0,0,0]}}},
                  "weapon.sprinting":{"animation_length":1,"bones":{"root":{"rotation":[0,0,-20]}}},
                  "weapon.aim":{"animation_length":1,"bones":{"root":{"rotation":[0,0,40]}}},
                  "weapon.fire":{"animation_length":0.15,"bones":{"root":{"rotation":[0,0,80]},"trigger":{"rotation":[0,0,5]}}},
                  "weapon.reload":{"animation_length":1,"bones":{"root":{"rotation":[0,0,70]}}},
                  "weapon.reload.out":{"animation_length":0.2,"bones":{"root":{"rotation":[0,0,10]}}}
                }}
                """, AzBakedAnimations.class);
        attachModel();
        var controllers = getAnimationControllerContainer();
        var action = controllers.getOrNull("base_controller");
        var body = context().boneCache().getBakedModel().getBoneOrNull("root");
        for (int i = 0; i <= 180; i++) {
            tick = i * .25;
            layers.pose("item", i < 10 || i >= 75 ? 1 : 0, i < 10 || i >= 75 ? 0 : i < 20 ? .5f : 1, true, 1.5);
            if (i == 21) {
                controllers.getOrNull("fire_controller").run(AzDispatchSide.SERVER,
                        AzSequence.create().play("weapon.fire").toAnimationSequence());
            }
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
            if (i == 25) {
                near(roll, 40);
                near(Math.toDegrees(context().boneCache().getBakedModel().getBoneOrNull("trigger").getRotZ()), 5);
            }
            if (i == 80 || i == 130) {
                near(roll, 70);
                near(layers.reloadWeight(), 1);
            }
            if (i == 140) near(roll, 10);
            if (i == 146) {
                if (!(roll < 10 && roll > -20)) throw new AssertionError("No action crossfade");
                near(layers.reloadWeight(), (roll + 20) / 30);
            }
            if (i == 180) near(layers.reloadWeight(), 0);
        }
    }
}
