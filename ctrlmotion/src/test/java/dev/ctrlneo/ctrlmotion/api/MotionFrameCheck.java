package dev.ctrlneo.ctrlmotion.api;

import dev.ctrlneo.ctrlmotion.api.client.FrameAnimationTimer;
import mod.azure.azurelib.common.animation.AzAnimatorConfig;

import java.util.ArrayList;
import java.util.List;

public final class MotionFrameCheck {
    private static void near(double actual, double expected) {
        if (!(Math.abs(actual - expected) < .00001))
            throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    public static void run() {
        var events = new AnimationEvents<String, Integer>();
        var delivered = new ArrayList<Integer>();
        events.submit("pulse", 1, 40.25, 1);
        events.submit("focus", 1, 40, 2);
        events.submit("pulse", 2, 40.25, 3);
        events.submit("focus", 2, 41, 4);
        if (events.submit("pulse", 2, 42, 5) || events.submit("pulse", 1, 43, 6))
            throw new AssertionError("Duplicate or out-of-order event accepted");

        var frames = new MotionFrame.Sampler<Float>();
        var clock = new FrameAnimationTimer(AzAnimatorConfig.defaultConfig());
        var pose = new PoseBlend();
        pose.advance(1, true, .2);
        var impulses = new ImpulseTrack();
        impulses.add(40, 1, 1, 1);
        var first = frames.sample(10, 40, .5f, time -> {
            events.dispatch(time.now(), event -> delivered.add(event.payload()));
            clock.sample(time);
            float weight = pose.sample(time.partialTick());
            return new MotionFrame<>(time, weight, new MotionFrame.Rotation(weight, 0, 0),
                    MotionFrame.zoom(.6, weight), impulses.sample(time.now(), 1));
        });
        if (first != frames.sample(10, 40, .9f, time -> { throw new AssertionError("Double evaluation"); }))
            throw new AssertionError("Lost frame");
        near(first.pose(), pose.sample(.5f));
        near(first.camera().pitch(), first.pose());
        near(first.fovScale(), 1 - .4 * first.pose());
        near(first.impulse().cameraPitch(), -.5);
        near(first.impulse().itemPitch(), .5);
        near(events.latest("pulse").age(first.time().now()), .25);
        events.dispatch(40.5, event -> delivered.add(event.payload()));
        if (!delivered.equals(List.of(2, 1, 3))) throw new AssertionError("Incorrect event order " + delivered);
        var next = frames.sample(11, 41, .25f, time -> {
            clock.sample(time);
            events.dispatch(time.now(), event -> delivered.add(event.payload()));
            return new MotionFrame<>(time, pose.sample(time.partialTick()), MotionFrame.Rotation.ZERO,
                    1, impulses.sample(time.now(), 1));
        });
        clock.sample(next.time());
        near(clock.getAnimTime(), .75);
        if (!delivered.equals(List.of(2, 1, 3, 4))) throw new AssertionError("Scheduled event lost");
        events.submit("pulse", 3, 44, 8);
        events.clear();
        frames.clear();
        events.dispatch(50, event -> { throw new AssertionError("Event after release"); });
        if (frames.current() != null || events.latest("focus") != null || !events.submit("pulse", 1, 60, 0))
            throw new AssertionError("Playback data leaked between selections");
    }
}
