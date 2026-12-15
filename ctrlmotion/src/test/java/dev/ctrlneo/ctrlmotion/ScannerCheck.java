package dev.ctrlneo.ctrlmotion;

import com.google.gson.GsonBuilder;
import dev.ctrlneo.ctrlmotion.api.ImpulseCheck;
import dev.ctrlneo.ctrlmotion.api.MotionFrameCheck;
import dev.ctrlneo.ctrlmotion.api.PlaybackInstances;
import dev.ctrlneo.ctrlmotion.api.PlaybackInstances.Hand;
import dev.ctrlneo.ctrlmotion.api.PlaybackInstances.Key;
import dev.ctrlneo.ctrlmotion.api.RigProfileCheck;
import dev.ctrlneo.ctrlmotion.api.PoseBlend;
import dev.ctrlneo.ctrlmotion.api.client.AnimationLayer;
import dev.ctrlneo.ctrlmotion.api.client.CameraTrack;
import dev.ctrlneo.ctrlmotion.api.client.HandFittingCheck;
import dev.ctrlneo.ctrlmotion.api.client.SocketCheck;
import mod.azure.azurelib.common.animation.*;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.parse.AzBakedAnimationsAdapter;
import mod.azure.azurelib.common.animation.parse.AzKeyframesAdapter;
import mod.azure.azurelib.common.animation.primitive.*;
import mod.azure.azurelib.common.model.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Tiny independent consumer, using no host classes, resources or controller names. */
public final class ScannerCheck extends AzAnimator<String, String> {
    private final AzBakedAnimations clips = new GsonBuilder()
            .registerTypeAdapter(AzBakedAnimations.class, new AzBakedAnimationsAdapter())
            .registerTypeAdapter(AzKeyframes.class, new AzKeyframesAdapter())
            .create().fromJson("""
                    {"animations":{
                      "rest":{"animation_length":1,"bones":{"dial":{"rotation":[0,0,0]}}},
                      "scan":{"animation_length":1,"bones":{"dial":{"rotation":[0,0,60]}}}
                    }}
                    """, AzBakedAnimations.class);
    private final AzBone dial;
    private AnimationLayer<String> rest, scan;
    private double tick;

    private ScannerCheck() {
        var template = new AzBone(new AzBoneMetadata(false, 0., false, "dial", null, false));
        template.saveInitialSnapshot();
        var cache = getOrCreateContext("scanner", "scanner").boneCache();
        cache.setActiveModel(new AzBakedModel(List.of(template)));
        dial = cache.getBakedModel().getBoneOrNull("dial");
        registerControllers(getAnimationControllerContainer());
    }

    @Override public AzAnimationTimer createAzAnimationTimer(AzAnimatorConfig config) {
        return new AzAnimationTimer(config) {
            public void tick() {}
            public double getAnimTime() { return ScannerCheck.this.tick; }
        };
    }

    @Override public void registerControllers(AzAnimationControllerContainer<String> controllers) {
        rest = new AnimationLayer<>(this, controllers, "background");
        scan = new AnimationLayer<>(this, controllers, "sweep");
    }

    @Override public ResourceLocation getAnimationLocation(String item) { return null; }
    @Override public AzBakedAnimation getAnimation(String item, String clip) { return clips.getAnimation(clip); }
    @Override protected void preAnimationSetup(String item, double time, float partialTick) {}

    private void sample(float weight) {
        rest.loop("scanner", "rest", 1);
        scan.loop("scanner", "scan", weight);
        animate("scanner", 0);
        tick += .25;
    }

    private static void near(double actual, double expected) {
        if (!(Math.abs(actual - expected) < .001)) throw new AssertionError(actual + " != " + expected);
    }

    private static void checkPlayheads() {
        var scanner = new ScannerCheck();
        scanner.sample(1);
        var layer = scanner.scan;
        var loop = layer.playhead("sweep");
        if (!loop.looping() || !loop.clip().equals("scan") || !loop.visible()) throw new AssertionError("Missing loop");
        var layerInfo = layer.inspect("scanner", new dev.ctrlneo.ctrlmotion.api.RigProfile.Layer("scan", "scan", List.of(), false));
        if (!layerInfo.state().equals("loop") || layerInfo.weight() != 1 || layerInfo.length() != 20)
            throw new AssertionError("Incorrect layer diagnostics " + layerInfo);
        scanner.sample(0);
        if (layer.playhead("sweep").visible()) throw new AssertionError("Unmuted loop");
        layer.stop();
        if (layer.playhead("sweep") != null) throw new AssertionError("Stale playhead");
        layer.weight(1);
        layer.playOnce("scanner", "scan", 42, 2);
        scanner.animate("scanner", 0);
        var head = layer.playhead("sweep");
        if (head.looping() || !head.visible() || head.run() != 42) throw new AssertionError("Invalid start " + head);
        near(head.tick(), 2);
        scanner.tick += 24;
        scanner.animate("scanner", 0);
        near(layer.playhead("sweep").tick(), 20);
        layer.playOnce("scanner", "scan", 43, 0);
        scanner.animate("scanner", 0);
        if (layer.playhead("sweep").run() != 43) throw new AssertionError("Lost retrigger");
        near(layer.playhead("sweep").tick(), 0);
        layer.sampleAt("scanner", "scan", 44, 6, 8, 1);
        scanner.animate("scanner", 0);
        near(layer.playhead("sweep").tick(), 15);
        layer.sampleAt("scanner", "scan", 44, 9, 8, 1);
        scanner.animate("scanner", 0);
        near(layer.playhead("sweep").tick(), 20);
    }

    public static void main(String[] args) throws Exception {
        var expected = System.getProperty("ctrlmotion.testArtifact");
        if (expected != null) {
            var actual = PoseBlend.class.getProtectionDomain().getCodeSource().getLocation();
            if (!java.nio.file.Files.isSameFile(java.nio.file.Path.of(actual.toURI()), java.nio.file.Path.of(expected)))
                throw new AssertionError("Scanner picked up the wrong library: " + actual);
            if (ScannerCheck.class.getResource("/dev/ctrlneo/roa/Roa.class") != null)
                throw new AssertionError("Host classes on standalone scanner classpath");
        }
        var blend = new PoseBlend();
        blend.advance(0, true, .2);
        near(blend.sample(4), .98);
        for (int frame = 0; frame < 24; frame++) blend.advance(1.0 / 6, true, .2);
        near(blend.sample(0), .98);
        double atTurn = blend.sample(0);
        blend.advance(0, false, .2);
        near(blend.sample(0), atTurn);
        blend.reset();
        near(blend.sample(1), 0);

        ImpulseCheck.run();
        MotionFrameCheck.run();
        RigProfileCheck.run();
        SocketCheck.run();
        checkPlayheads();
        HandFittingCheck.run();
        var released = new ArrayList<Key>();
        var instances = new PlaybackInstances<ScannerCheck>((key, state) -> {
            state.scan.stop();
            released.add(key);
        });
        var rig = ResourceLocation.parse("example:scanner");
        var holder = UUID.randomUUID();
        var item = UUID.randomUUID();
        var view = ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        var main = new Key(rig, holder, item, Hand.MAIN, view);
        var off = new Key(rig, holder, item, Hand.OFF, view);
        var a = instances.acquire(main, ScannerCheck::new);
        var b = instances.acquire(off, ScannerCheck::new);
        var left = a.state();
        var right = b.state();
        if (a != instances.acquire(main, ScannerCheck::new) || left == right)
            throw new AssertionError("Unstable playback identity");
        for (int i = 0; i < 12; ++i) {
            a.update(i, (state, elapsed) -> state.sample(.5f));
            b.update(i, (state, elapsed) -> state.sample(1));
            if (a.update(i, (state, elapsed) -> state.sample(0))) throw new AssertionError("Duplicate update");
        }
        near(Math.toDegrees(left.dial.getRotZ()), 30);
        near(Math.toDegrees(right.dial.getRotZ()), 60);
        var camera = new CameraTrack<ScannerCheck>();
        camera.capture(left, left.dial);
        camera.consume(right, 1);
        near(camera.rollDegrees(), 0);
        camera.capture(left, left.dial);
        camera.consume(left, .5f);
        near(camera.rollDegrees(), -15);
        camera.consume(left, 1);
        near(camera.rollDegrees(), 0);

        // A host owns the clock. A repeated render at a different wall time
        // must keep the same frame, even when two instances use the same clip.
        var sweep = left.getAnimationControllerContainer().getOrNull("sweep");
        left.scan.sampleAt("scanner", "scan", 1, 2.5, 10, .5);
        left.animate("scanner", 0);
        near(sweep.sampleTick(), 5);
        left.tick += 8;
        left.scan.sampleAt("scanner", "scan", 1, 2.5, 10, .5);
        left.animate("scanner", 0);
        near(sweep.sampleTick(), 5);
        left.scan.stop();
        left.animate("scanner", 0);
        near(left.scan.activeWeight(), 0);
        near(right.scan.activeWeight(), 1);

        var copy = new Key(rig, holder, UUID.randomUUID(), Hand.MAIN, view);
        var remote = new Key(rig, UUID.randomUUID(), item, Hand.MAIN, view);
        var preview = new Key(rig, holder, item, Hand.MAIN, ItemDisplayContext.GUI);
        for (var key : List.of(copy, remote, preview)) {
            if (instances.acquire(key, ScannerCheck::new).state() == left)
                throw new AssertionError("Shared clock for " + key);
        }
        if (a.update(8, (state, elapsed) -> state.sample(0))) throw new AssertionError("Stale tick");
        instances.identify(a, UUID.randomUUID());
        if (instances.find(main) != null || instances.find(a.key()) != a || a.state() != left)
            throw new AssertionError("Lost state on identity sync");
        if (!a.update(15, (state, elapsed) -> near(elapsed, 4))) throw new AssertionError("Lost tick");
        instances.release(b);
        var replacement = instances.acquire(off, ScannerCheck::new);
        instances.release(b);
        if (b.update(50, (state, elapsed) -> state.sample(1)) || !b.released() || b.id() == replacement.id()
                || instances.find(off) != replacement || released.size() != 1)
            throw new AssertionError("Stale session affected a new selection");
        instances.releaseHolder(holder);
        if (!a.released() || instances.find(remote) == null || released.size() != 5)
            throw new AssertionError("Holder cleanup affected another holder");
        instances.clear();
        instances.clear();
        if (instances.find(remote) != null || released.size() != 6) throw new AssertionError("Incomplete disconnect");
    }
}
