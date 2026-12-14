package dev.ctrlneo.ctrlmotion.api;

import java.util.ArrayList;
import java.util.List;

/** Per-view impulses sampled in absolute game ticks. The host applies the result. */
public final class ImpulseTrack {
    public record Sample(float cameraPitch, float cameraYaw, float itemPitch, float itemYaw) {}
    public record Timing(double cameraRise, double cameraReturn, double itemRise, double itemReturn) {
        public Timing {
            if (!(cameraRise > 0 && cameraReturn > 0 && itemRise > 0 && itemReturn > 0)
                    || !Double.isFinite(cameraRise + cameraReturn + itemRise + itemReturn))
                throw new IllegalArgumentException("Impulse durations must be finite and positive");
        }
    }
    private record Kick(double start, Timing timing, float pitch, float yaw) {}
    private final List<Kick> kicks = new ArrayList<>();
    private int firstVisibleKick;

    public void add(double time, double riseTicks, float pitch, float yaw) {
        add(time, new Timing(riseTicks, 12, 1, 7), pitch, yaw);
    }

    public void add(double time, Timing timing, float pitch, float yaw) {
        kicks.add(new Kick(time, java.util.Objects.requireNonNull(timing), pitch, yaw));
    }

    static double cameraCurve(double age, double rise) {
        return cameraCurve(age, rise, 12);
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    static double cameraCurve(double age, double rise, double recovery) {
        if (age <= 0 || age >= rise + recovery) return 0;
        if (age < rise) return smooth(age / rise);
        double t = (age - rise) / recovery;
        return 1 - t * t * t * (10 + t * (-15 + 6 * t));
    }

    // Fast initial push, a wider peak and one small undershoot before rest.
    static double itemCurve(double age, double rise, double recovery) {
        if (age <= 0 || age >= rise + recovery) return 0;
        if (age < rise) return smooth(age / rise);
        double t = (age - rise) / recovery;
        return t < .62 ? 1 - 1.09 * smooth(t / .62) : -.09 * (1 - smooth((t - .62) / .38));
    }

    /** Sample in chronological order, discarding completed impulses. */
    public Sample sample(double time, double itemStrength) {
        float pitch = 0, yaw = 0;
        float itemPitch = 0, itemYaw = 0;
        for (int i = kicks.size() - 1; i >= 0; --i) {
            Kick kick = kicks.get(i);
            double age = time - kick.start;
            Timing timing = kick.timing;
            if (age >= timing.cameraRise + timing.cameraReturn
                    && (i < firstVisibleKick || age >= timing.itemRise + timing.itemReturn)) {
                kicks.remove(i);
                if (i < firstVisibleKick) firstVisibleKick--;
                continue;
            }
            double camera = cameraCurve(age, timing.cameraRise, timing.cameraReturn);
            double item = i < firstVisibleKick ? 0 : itemCurve(age, timing.itemRise, timing.itemReturn) * itemStrength;
            pitch -= kick.pitch * camera;
            yaw += kick.yaw * camera;
            itemPitch += kick.pitch * item;
            itemYaw += kick.yaw * item;
        }
        return new Sample(pitch, yaw, itemPitch, itemYaw);
    }

    /** Retire the current model while its camera motion finishes. */
    public void releaseItem() {
        firstVisibleKick = kicks.size();
    }

    public boolean isEmpty() { return kicks.isEmpty(); }

    public void reset() {
        kicks.clear();
        firstVisibleKick = 0;
    }
}
