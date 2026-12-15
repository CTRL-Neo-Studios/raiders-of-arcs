package dev.ctrlneo.roa.foundation.animations.animators;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import dev.ctrlneo.ctrlmotion.api.AnimationEvents;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.ctrlmotion.api.RigProfileJson;
import dev.ctrlneo.ctrlmotion.api.client.RigResources;
import dev.ctrlneo.roa.foundation.animations.controller.guns.KettleGunAnimatorController;
import dev.ctrlneo.roa.foundation.client.GunPlayback;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;
import dev.ctrlneo.roa.foundation.client.renderer.ShellCheck;
import dev.ctrlneo.roa.foundation.client.RoaRigProfiles;
import dev.ctrlneo.roa.foundation.data.components.GunReloadComponent;
import dev.ctrlneo.roa.foundation.data.components.GunStateComponent;
import dev.ctrlneo.roa.foundation.data.structures.ReloadType;
import mod.azure.azurelib.common.animation.*;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.dispatch.AzDispatchSide;
import mod.azure.azurelib.common.animation.dispatch.command.sequence.AzSequence;
import mod.azure.azurelib.common.animation.parse.*;
import mod.azure.azurelib.common.animation.primitive.*;
import mod.azure.azurelib.common.model.*;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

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
    private RigProfile loaded;

    @Override
    public AzAnimationTimer createAzAnimationTimer(AzAnimatorConfig config) {
        return new AzAnimationTimer(config) {
            public void tick() {}
            public double getAnimTime() { return AnimationPlaybackCheck.this.tick; }
        };
    }

    @Override
    public void registerControllers(AzAnimationControllerContainer<String> controllers) {
        layers = new GunAnimationLayers<>(this, controllers, loaded);
    }

    @Override public ResourceLocation getAnimationLocation(String item) { return null; }
    @Override public AzBakedAnimation getAnimation(String item, String clip) { return data.getAnimation(clip); }
    @Override protected void preAnimationSetup(String item, double time, float partialTick) {}

    public static void main(String[] args) throws Exception {
        checkParticleProjection();
        ShellCheck.run();
        var pose = new GunPlayback(true);
        var curve = RoaRigProfiles.DAMPED;
        for (int i = 0; i < 2; i++) pose.advance(1, true, true, .2, curve, .2, curve);
        float atTurn = pose.aimWeight(1);
        float before = pose.aimWeight(.999f);
        near(pose.sprintWeight(1), atTurn);
        pose.advance(1, false, false, .2, curve, .2, curve);
        near(pose.aimWeight(0), atTurn);
        near(pose.aimWeight(.001f) - atTurn, atTurn - before);
        near(pose.aimWeight(1), pose.sprintWeight(1));
        if (pose.aimWeight(1) >= atTurn) throw new AssertionError("No reversal");
        var gson = new GsonBuilder()
                .registerTypeAdapter(AzBakedAnimations.class, new AzBakedAnimationsAdapter())
                .registerTypeAdapter(AzKeyframes.class, new AzKeyframesAdapter()).create();
        for (var rig : List.of("kettle", "rattler")) {
            String reference = new AnimationPlaybackCheck().checkRig(gson, rig, true);
            String sampled = new AnimationPlaybackCheck().checkRig(gson, rig, false);
            if (!sampled.equals(reference)) throw new AssertionError(rig + " differs from dispatched playback");
        }
        new AnimationPlaybackCheck().checkLayers(gson);
        new AnimationPlaybackCheck().checkCustomLayers(gson);
    }

    private static void checkParticleProjection() {
        for (float aspect : new float[]{4f/3, 16f/9, 21f/9}) {
            for (float zoom : new float[]{1f, .65f}) {
                var hand = new Matrix4f().perspective(1.22f * zoom, aspect, .05f, 256);
                var world = new Matrix4f().perspective(1.73f * zoom, aspect, .05f, 256)
                        .translate(.02f, -.03f, 0).rotateXYZ(.38f, -1.15f, .04f);
                var eye = new Vector3f(.4f, -.35f, -1.8f);
                var offset = FirstPersonEffects.worldOffset(eye, hand, world);
                var point = world.transformProject(offset);
                near(point.distance(hand.transformProject(eye)), 0);
            }
        }
    }

    private static void near(double actual, double expected) {
        if (Math.abs(actual - expected) > .001 || !Double.isFinite(actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    private String checkRig(Gson gson, String name, boolean dispatched) throws Exception {
        var rig = GunAzItemAnimator.defaultRig(name);
        try (var profile = new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream(
                "/assets/roa/ctrlmotion/rigs/" + name + ".json")), StandardCharsets.UTF_8);
             var geometry = new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream(
                     "/assets/roa/" + rig.geometry().getPath())), StandardCharsets.UTF_8)) {
            var parsed = RigProfileJson.read(rig.id(), profile);
            var parents = RigResources.parents(JsonParser.parseReader(geometry).getAsJsonObject());
            RoaRigProfiles.validate(parsed, parents);
            loaded = dispatched ? RoaRigProfiles.defaults(rig) : parsed;
            if (!rig.geometry().equals(parsed.rig().geometry()) || !rig.animations().equals(parsed.rig().animations())
                    || !rig.texture().equals(parsed.rig().texture())) throw new AssertionError("Unexpected rig assets");
            try (var clips = new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream(
                    "/assets/roa/" + rig.animations().getPath())), StandardCharsets.UTF_8)) {
                parsed.validate(parents, JsonParser.parseReader(clips).getAsJsonObject().getAsJsonObject("animations").keySet());
            }
        }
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

        for (var clip : List.of("weapon.idle", "weapon.aim", "weapon.fire", "weapon.sprinting"))
            Objects.requireNonNull(data.getAnimation(clip), name + " missing " + clip);
        boolean kettle = name.equals("kettle");
        var profile = new KettleGunAnimatorController();
        var config = new GunReloadComponent(ReloadType.ONE_SHOT, 6, 1);
        var active = GunStateComponent.DEFAULT.withReloading(true, 33, 0);
        if (kettle) {
            near(data.getAnimation("weapon.reload").length(), profile.getReloadState().getDurationTicks());
        }
        var bones = attachModel();
        var controllers = getAnimationControllerContainer();
        var action = controllers.getOrNull("reload");
        // Record the exact local transforms for comparisons across builds. A new
        // artist export may change this fingerprint without breaking playback.
        var digest = java.security.MessageDigest.getInstance("SHA-256");
        var frame = java.nio.ByteBuffer.allocate(9 * Float.BYTES);
        var events = new AnimationEvents<String, Void>();
        events.submit("draw", 1, 0, null);
        for (int i = 0; i <= 640; i++) {
            tick = i * .25;
            float sprint = i >= 32 && i < 80 ? 1 : 0;
            float aim = i >= 70 && i < 100 ? (i - 70) / 30f : i >= 100 && i < 115 ? 1 : 0;
            layers.pose("item", sprint, aim, 2);
            if (!dispatched) {
                var state = i < 116 ? GunStateComponent.DEFAULT : i < 612 ? active : active.completeReload(153);
                layers.reload("item", profile, state, config, tick, 2);
            }
            if (i == 103 || i == 620) {
                if (dispatched) controllers.getOrNull("fire_controller").run(AzDispatchSide.SERVER,
                        AzSequence.create().play(profile.getFireState().getAnimationName()).toAnimationSequence());
                else events.submit("fire", i, tick, null);
            }
            events.dispatch(tick, event -> {});
            layers.oneShots("item", events, tick);
            if (dispatched && kettle && i == 132) {
                var phase = profile.getReloadState();
                action.run(AzDispatchSide.SERVER, AzSequence.create()
                        .then(phase.getAnimationName(), phase.getPlayBehavior()).toAnimationSequence());
            }
            animate("item", 0);
            if (!dispatched && kettle) {
                double t = Math.clamp(Math.min(tick - 29, 155 - tick) / 2, 0, 1);
                near(layers.reloadWeight(), t * t * (3 - 2 * t));
                if (tick == 1) near(layers.handFitWeight(), 0);
                if (tick >= 8) near(layers.handFitWeight(), 1 - layers.reloadWeight());
                if (tick > 29 && tick < 155) {
                    near(action.sampleTick(), Math.clamp(tick - 33, 0, 120));
                }
            }
            for (var bone : bones) {
                frame.clear();
                frame.putFloat(bone.getPosX()).putFloat(bone.getPosY()).putFloat(bone.getPosZ());
                frame.putFloat(bone.getRotX()).putFloat(bone.getRotY()).putFloat(bone.getRotZ());
                frame.putFloat(bone.getScaleX()).putFloat(bone.getScaleY()).putFloat(bone.getScaleZ());
                frame.flip();
                while (frame.hasRemaining())
                    if (!Float.isFinite(frame.getFloat())) throw new AssertionError(name + " at " + tick);
                // Compare all 480 main clip frames to a direct AzureLib dispatch.
                // The entry and release now deliberately use different transforms.
                if (!kettle || i < 116 || (i >= 132 && i < 612)) digest.update(frame.array());
            }
        }
        var result = java.util.HexFormat.of().formatHex(digest.digest());
        System.out.println(name + (dispatched ? " reference " : " sampled ") + result);
        if (!dispatched && kettle) {
            var fast = new GunReloadComponent(ReloadType.ONE_SHOT, 3, 1);
            var joined = active.withReloading(true, 130, 0);
            layers.pose("item", 0, 0, 2);
            // Deliberately decouple AzureLib wall time from the synchronized clock.
            for (double age : new double[]{30, 31, 29, 48.25}) {
                tick += 3;
                layers.reload("item", profile, joined, fast, 130 + age, 2);
                animate("item", 0);
                near(action.sampleTick(), age == 29 ? 62 : age * 2);
            }
        }
        return result;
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

    private void checkCustomLayers(Gson gson) {
        var defaults = RoaRigProfiles.defaults(GunAzItemAnimator.defaultRig("example"));
        // Aim runs before sprint on this rig. Only the root may be overridden by sprint.
        loaded = new RigProfile(defaults.rig(), List.of(defaults.layer("idle"),
                new RigProfile.Layer("aim", "focus", List.of(), false),
                new RigProfile.Layer("sprint", "move", List.of("root"), false),
                defaults.layer("draw"), defaults.layer("fire"), defaults.layer("reload")),
                defaults.transitions(), defaults.hands(), null);
        data = gson.fromJson("""
                {"animations":{
                  "weapon.idle":{"animation_length":1,"bones":{"root":{"rotation":[0,0,0]}}},
                  "focus":{"animation_length":1,"bones":{"root":{"rotation":[0,0,10]},"child":{"rotation":[0,0,20]}}},
                  "move":{"animation_length":1,"bones":{"root":{"rotation":[0,0,30]},"child":{"rotation":[0,0,40]}}}
                }}
                """, AzBakedAnimations.class);
        attachModel();
        for (tick = 0; tick < 4; tick++) {
            layers.pose("item", 1, 1, 2);
            animate("item", 0f);
        }
        var model = context().boneCache().getBakedModel();
        near(Math.toDegrees(model.getBoneOrNull("root").getRotZ()), 30);
        near(Math.toDegrees(model.getBoneOrNull("child").getRotZ()), 20);
    }

    private void checkLayers(Gson gson) {
        loaded = RoaRigProfiles.defaults(GunAzItemAnimator.defaultRig("kettle"));
        var profile = new KettleGunAnimatorController();
        // Constant, distinct rotations make blend checks independent of artist edits.
        data = gson.fromJson("""
                {"animations":{
                  "weapon.idle":{"animation_length":1,"bones":{"root":{"rotation":[0,0,0]}}},
                  "weapon.sprinting":{"animation_length":1,"bones":{"root":{"rotation":[0,0,-20]}}},
                  "weapon.aim":{"animation_length":1,"bones":{"root":{"rotation":[0,0,40]}}},
                  "weapon.fire":{"animation_length":0.15,"bones":{"root":{"rotation":[0,0,80]},"trigger":{"rotation":[0,0,5]}}},
                  "weapon.reload":{"animation_length":1,"bones":{"root":{"rotation":[0,0,70]}}},
                  "weapon.reload.3round":{"animation_length":1,"bones":{"root":{"rotation":[0,0,30]}}},
                  "weapon.reload.1round":{"animation_length":1,"bones":{"root":{"rotation":[0,0,12]}}}
                }}
                """, AzBakedAnimations.class);
        attachModel();
        var controllers = getAnimationControllerContainer();
        var action = controllers.getOrNull("reload");
        var body = context().boneCache().getBakedModel().getBoneOrNull("root");
        var config = new GunReloadComponent(ReloadType.ONE_SHOT, 1, 1);
        var active = GunStateComponent.DEFAULT.withReloading(true, 10, 0);
        for (int i = 0; i <= 180; i++) {
            tick = i * .25;
            // F3+T replaces the model on a cached animator. Exercise an active
            // crossfade, synchronized action and return to locomotion.
            if (i == 12 || i == 78 || i == 145) {
                var cache = context().boneCache();
                cache.setActiveModel(cache.getTemplateModel().deepCopy());
                body = cache.getBakedModel().getBoneOrNull("root");
            }
            layers.pose("item", i < 10 || i >= 75 ? 1 : 0, i < 10 || i >= 75 ? 0 : i < 20 ? .5f : 1, 1.5);
            if (i == 21) {
                controllers.getOrNull("fire_controller").run(AzDispatchSide.SERVER,
                        AzSequence.create().play("weapon.fire").toAnimationSequence());
            }
            var state = i < 24 ? GunStateComponent.DEFAULT : i < 132 ? active : active.completeReload(33);
            layers.reload("item", profile, state, config, tick, 1.5);
            animate("item", 0f);
            double roll = Math.toDegrees(body.getRotZ());
            if (i == 5 || i == 180) near(roll, -20);
            if (i == 15) near(roll, 20);
            if (i == 23) {
                near(roll, 40);
                near(Math.toDegrees(context().boneCache().getBakedModel().getBoneOrNull("trigger").getRotZ()), 5);
            }
            if (i == 27) {
                near(layers.reloadWeight(), .5);
                near(roll, 55);
            }
            if (i == 80 || i == 130) {
                near(roll, 70);
                near(layers.reloadWeight(), 1);
            }
            if (i == 135) {
                near(layers.reloadWeight(), .5);
                near(roll, 25);
                near(action.sampleTick(), 20);
            }
            if (i >= 138) near(layers.reloadWeight(), 0);
        }

        var sequential = new GunReloadComponent(ReloadType.SEQUENTIAL, 1, 3);
        var first = active.withReloading(true, 51, 3);
        var next = first.startNextSequence(71, 3);
        var last = next.startNextSequence(91, 1);
        for (var state : List.of(first, next, last)) {
            for (double age : new double[]{-1, 0, 5.5, 19.75}) {
                tick += .25;
                layers.reload("item", profile, state, sequential, state.reloadStartTime() + age, 2);
                animate("item", 0);
                near(action.sampleTick(), Math.max(0, age));
                near(Math.toDegrees(body.getRotZ()), state == last ? 12 : 30);
            }
        }
        var interrupted = last.startNextSequence(111, 3);
        layers.reload("item", profile, interrupted, sequential, 114, 2);
        animate("item", 0);
        near(action.sampleTick(), 3);
        var cancelled = interrupted.cancelReload(115);
        layers.reload("item", profile, cancelled, sequential, 116, 2);
        animate("item", 0);
        near(action.sampleTick(), 3);
        near(layers.reloadWeight(), .5);
        near(layers.handFitWeight(), .5);
        layers.reload("item", profile, cancelled, sequential, 119, 2);
        animate("item", 0);
        near(layers.reloadWeight(), 0);
        near(layers.handFitWeight(), 1);
        layers.reload("item", profile, first.startNextSequence(120, 3), sequential, 123, 2);
        animate("item", 0);
        near(action.sampleTick(), 3);
        // A corrected round count at the same tick must not leave the previous clip visible.
        layers.reload("item", profile, first.startNextSequence(120, 2), sequential, 123, 2);
        animate("item", 0);
        near(layers.reloadWeight(), 0);
        if (!action.stateMachine().isStopped()) throw new AssertionError("Missing clip left stale playback");

        // First observation can be during the exit itself or after it has expired.
        var completed = last.completeReload(150);
        layers.reload("item", profile, completed, sequential, 151.5, 2);
        animate("item", 0);
        near(action.sampleTick(), 20);
        near(layers.reloadWeight(), .15625);
        near(Math.toDegrees(body.getRotZ()), -20 + 32 * .15625);
        layers.reload("item", profile, completed, sequential, 170, 2);
        animate("item", 0);
        near(layers.reloadWeight(), 0);
        layers.reload("item", profile, completed, sequential, 151, 2);
        animate("item", 0);
        near(layers.reloadWeight(), 0);

        // Cancel halfway into a four-tick blend. Keep both the frame and the partial weight.
        var early = active.withReloading(true, 180, 0);
        layers.reload("item", profile, early, config, 178, 4);
        animate("item", 0);
        near(layers.reloadWeight(), .5);
        layers.reload("item", profile, early.cancelReload(178), config, 180, 4);
        animate("item", 0);
        near(action.sampleTick(), 0);
        near(layers.reloadWeight(), .25);
        near(Math.toDegrees(body.getRotZ()), 2.5);

        var instant = active.withReloading(true, 190, 0);
        layers.reload("item", profile, instant, config, 186, 0);
        animate("item", 0);
        near(layers.reloadWeight(), 1);
        layers.reload("item", profile, instant.completeReload(210), config, 210, 0);
        animate("item", 0);
        near(layers.reloadWeight(), 0);
    }
}
