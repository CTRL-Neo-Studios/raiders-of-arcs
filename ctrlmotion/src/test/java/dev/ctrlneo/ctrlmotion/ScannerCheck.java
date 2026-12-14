package dev.ctrlneo.ctrlmotion;

import com.google.gson.GsonBuilder;
import dev.ctrlneo.ctrlmotion.api.ImpulseCheck;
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

import java.util.List;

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
        SocketCheck.run();
        HandFittingCheck.run();
        var left = new ScannerCheck();
        var right = new ScannerCheck();
        for (int i = 0; i < 12; ++i) {
            left.sample(.5f);
            right.sample(1);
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
    }
}
