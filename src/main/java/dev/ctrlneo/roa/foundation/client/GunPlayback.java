package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.AnimationEvents;
import dev.ctrlneo.ctrlmotion.api.MarkerTimeline;
import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.ctrlmotion.api.PoseBlend;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;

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
    private RigProfile.Transition aimCurve = RoaRigProfiles.DAMPED;
    private RigProfile.Transition sprintCurve = RoaRigProfiles.DAMPED;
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
        this.aimCurve = aimCurve;
        this.sprintCurve = sprintCurve;
        aim.advance(elapsed, aiming, aimSeconds);
        sprint.advance(elapsed, sprinting, sprintSeconds);
    }

    public float aimWeight(float partialTick) {
        return (float) aimCurve.apply(aim.sample(partialTick));
    }

    public float sprintWeight(float partialTick) {
        return (float) sprintCurve.apply(sprint.sample(partialTick));
    }
}
