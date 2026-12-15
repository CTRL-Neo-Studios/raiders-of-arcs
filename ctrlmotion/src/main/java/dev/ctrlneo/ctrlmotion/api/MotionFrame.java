package dev.ctrlneo.ctrlmotion.api;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** A single render sample. The host supplies an immutable pose and decides how to apply the outputs. */
public record MotionFrame<P>(Time time, P pose, Rotation camera, double fovScale, ImpulseTrack.Sample impulse,
                             Map<String, SocketTransform> sockets, List<MarkerTimeline.Hit> markers) {
    public MotionFrame(Time time, P pose, Rotation camera, double fovScale, ImpulseTrack.Sample impulse) {
        this(time, pose, camera, fovScale, impulse, Map.of(), List.of());
    }

    public record Time(long frame, long tick, float partialTick) {
        public Time {
            if (!Float.isFinite(partialTick) || partialTick < 0 || partialTick > 1)
                throw new IllegalArgumentException("Expected a fraction of a tick");
        }

        public double now() { return (double) tick + partialTick; }
    }

    /** Visual camera rotation, in degrees. Separate from the player's look impulse. */
    public record Rotation(float pitch, float yaw, float roll) {
        public static final Rotation ZERO = new Rotation(0, 0, 0);
    }

    public MotionFrame {
        Objects.requireNonNull(time);
        Objects.requireNonNull(pose);
        Objects.requireNonNull(camera);
        Objects.requireNonNull(impulse);
        sockets = Map.copyOf(sockets);
        markers = List.copyOf(markers);
        if (!Double.isFinite(fovScale) || fovScale <= 0) throw new IllegalArgumentException("Invalid FOV scale");
    }

    public static double zoom(double multiplier, double weight) {
        if (!(multiplier > 0) || !Double.isFinite(multiplier)) return 1;
        return 1 + (multiplier - 1) * Math.clamp(weight, 0, 1);
    }

    /** One cache per playback. The first pass fixes the fractional time for every pass in the frame. */
    public static final class Sampler<P> {
        private MotionFrame<P> current;

        public MotionFrame<P> sample(long frame, long tick, float fraction, Function<Time, MotionFrame<P>> evaluate) {
            if (current != null && current.time.frame() == frame) return current;
            var time = new Time(frame, tick, fraction);
            var next = evaluate.apply(time);
            if (!time.equals(next.time)) throw new IllegalArgumentException("Mismatched frame time");
            current = next;
            return current;
        }

        public MotionFrame<P> current() { return current; }
        public void clear() { current = null; }
    }
}
