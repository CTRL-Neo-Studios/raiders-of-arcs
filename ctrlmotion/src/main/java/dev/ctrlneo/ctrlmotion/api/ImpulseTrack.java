package dev.ctrlneo.ctrlmotion.api;

import java.util.ArrayList;
import java.util.List;

/** Per-view impulses sampled in absolute game ticks. The host applies the result. */
public final class ImpulseTrack {
    public record Sample(float cameraPitch, float cameraYaw, float itemPitch, float itemYaw) {}
    private record Kick(double start, double rise, float pitch, float yaw) {}
    private final List<Kick> kicks = new ArrayList<>();
    private int firstVisibleKick;

    public void add(double time, double riseTicks, float pitch, float yaw) {
        if (!(riseTicks > 0) || !Double.isFinite(riseTicks)) throw new IllegalArgumentException("Invalid rise time");
        kicks.add(new Kick(time, riseTicks, pitch, yaw));
    }

    // Smooth attack followed by the existing twelve-tick recovery. Sampling
    // absolute game time avoids frame-rate-dependent accumulation and pause drift.
    static double cameraCurve(double age, double rise) {
        if (age <= 0 || age >= rise + 12) return 0;
        if (age < rise) {
            double t = age / rise;
            return t * t * (3 - 2 * t);
        }
        double t = (age - rise) / 12;
        return 1 - t * t * t * (10 + t * (-15 + 6 * t));
    }

    static double itemCurve(double age) {
        if (age <= 0 || age >= 8) return 0;
        return 2.25 * Math.exp(-1.1 * age) * Math.sin(1.45 * age);
    }

    /** Sample in chronological order, discarding completed impulses. */
    public Sample sample(double time, double itemStrength) {
        float pitch = 0, yaw = 0;
        float itemPitch = 0, itemYaw = 0;
        for (int i = kicks.size() - 1; i >= 0; --i) {
            Kick kick = kicks.get(i);
            double age = time - kick.start;
            if (age >= kick.rise + 12) {
                kicks.remove(i);
                if (i < firstVisibleKick) firstVisibleKick--;
                continue;
            }
            double camera = cameraCurve(age, kick.rise);
            double item = i < firstVisibleKick ? 0 : itemCurve(age) * itemStrength;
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
