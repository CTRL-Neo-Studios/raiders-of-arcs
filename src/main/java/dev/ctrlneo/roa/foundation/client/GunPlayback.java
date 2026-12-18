package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.AnimationEvents;
import dev.ctrlneo.ctrlmotion.api.MarkerTimeline;
import dev.ctrlneo.ctrlmotion.api.MotionDiagnostics;
import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.ctrlmotion.api.PoseBlend;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;

import java.util.List;
import java.util.UUID;

/** Mutable pose inputs for one equipped item. Sampling never advances either track. */
public final class GunPlayback {
    public record Pose(float aim, float sprint, float reload) {}
    public record Kick(float pitch, float yaw) {}
    private final AnimationEvents<String, Kick> events = new AnimationEvents<>();
    private final FirstPersonEffects effects = new FirstPersonEffects();
    final MarkerTimeline markers = new MarkerTimeline();
    final MotionFrame.Sampler<Pose> frames = new MotionFrame.Sampler<>();
    private final PoseBlend aim = new PoseBlend();
    private final PoseBlend sprint = new PoseBlend();
    private final GunBlend ads = new GunBlend("aim", "item ADS", RigProfile.Curve.LINEAR, .025);
    private final GunBlend run = new GunBlend("sprint", "client", RigProfile.Curve.LINEAR, .025);
    boolean aiming, persistent;
    UUID viewAlias;

    public GunPlayback(boolean persistent) {
        this.persistent = persistent;
    }

    public FirstPersonEffects effects() { return effects; }
    public AnimationEvents<String, Kick> events() { return events; }
    public MotionFrame<Pose> frame() { return frames.current(); }

    void release() {
        frames.clear();
        events.clear();
        effects.clear();
    }

    public void advance(double elapsed, boolean aiming, boolean sprinting,
                        double aimSeconds, RigProfile.Transition aimCurve,
                        double sprintSeconds, RigProfile.Transition sprintCurve) {
        advance(elapsed, aiming, sprinting, aimSeconds, aimCurve, sprintSeconds, sprintCurve, 1);
    }

    void advance(double elapsed, boolean aiming, boolean sprinting,
                 double aimSeconds, RigProfile.Transition aimCurve,
                 double sprintSeconds, RigProfile.Transition sprintCurve, double aimScale) {
        ads.configure(aimCurve, aimSeconds, aimScale);
        run.configure(sprintCurve, sprintSeconds, 1);
        aim.advance(elapsed, aiming, ads.seconds(aiming), ads.curve(aiming));
        sprint.advance(elapsed, sprinting, run.seconds(sprinting), run.curve(sprinting));
    }

    public void inspect(List<MotionDiagnostics.Blend> out) {
        ads.inspect(out);
        run.inspect(out);
    }

    public float aimWeight(float partialTick) {
        return aim.sample(partialTick);
    }

    public float sprintWeight(float partialTick) {
        return sprint.sample(partialTick);
    }
}
