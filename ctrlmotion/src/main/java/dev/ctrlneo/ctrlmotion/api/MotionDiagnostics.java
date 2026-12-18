package dev.ctrlneo.ctrlmotion.api;

import java.util.ArrayDeque;
import java.util.List;

/** Optional, bounded render-thread history. Freezing the inspector never pauses a controller. */
public final class MotionDiagnostics<P> {
    public record Layer(String role, String clip, String state, float weight, double tick, double length) {}

    public record Blend(String role, boolean entering, double seconds, RigProfile.Curve curve,
                        String secondsSource, String curveSource) {}

    public record Snapshot<P>(RigProfile profile, MotionFrame<P> frame, List<Layer> layers, List<Blend> blends) {
        public Snapshot(RigProfile profile, MotionFrame<P> frame, List<Layer> layers) {
            this(profile, frame, layers, List.of());
        }

        public Snapshot {
            layers = List.copyOf(layers);
            blends = List.copyOf(blends);
        }
    }

    private final int capacity;
    private final ArrayDeque<Snapshot<P>> history = new ArrayDeque<>();
    private int offset = -1;

    public MotionDiagnostics(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("History needs a positive capacity");
        this.capacity = capacity;
    }

    public void capture(RigProfile profile, MotionFrame<P> frame, List<Layer> layers) {
        capture(profile, frame, layers, List.of());
    }

    public void capture(RigProfile profile, MotionFrame<P> frame, List<Layer> layers, List<Blend> blends) {
        if (!history.isEmpty() && history.getFirst().profile() != profile) clear();
        if (frozen() || !history.isEmpty() && history.getFirst().frame().time().frame() >= frame.time().frame()) return;
        if (history.size() == capacity) history.removeLast();
        history.addFirst(new Snapshot<>(profile, frame, layers, blends));
    }

    public boolean frozen() { return offset >= 0; }
    public int age() { return Math.max(0, offset); }
    public int size() { return history.size(); }
    public void resume() { offset = -1; }

    /** Positive values move back. Zero freezes the current sample. */
    public void step(int frames) {
        if (!history.isEmpty()) offset = Math.clamp((long) age() + frames, 0, history.size() - 1);
    }

    public Snapshot<P> selected() {
        if (age() == 0) return history.peekFirst();
        return history.stream().skip(age()).findFirst().orElseThrow();
    }

    /** Most recent cue frame at or before the inspected sample. */
    public Snapshot<P> lastMarker() {
        int skip = age();
        for (var sample : history)
            if (skip-- <= 0 && !sample.frame().markers().isEmpty()) return sample;
        return null;
    }

    public void clear() {
        history.clear();
        resume();
    }
}
