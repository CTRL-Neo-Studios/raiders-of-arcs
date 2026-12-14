package dev.ctrlneo.ctrlmotion.api;

/** Critically damped step. Reversing changes the target and preserves velocity. */
public final class PoseBlend {
    private double position, velocity, target, rate;

    public void advance(double elapsedTicks, boolean active, double durationSeconds) {
        double delta = position - target;
        double slope = velocity + rate * delta;
        double decay = Math.exp(-rate * elapsedTicks);
        position = target + (delta + slope * elapsedTicks) * decay;
        velocity = (velocity - slope * rate * elapsedTicks) * decay;
        target = active ? 1 : 0;
        // A step from rest covers 98% of the distance in the configured time.
        rate = 5.834 / Math.max(.5, durationSeconds * 20);
    }

    /** Read-only evaluation, safe for repeated hand, FOV and camera passes. */
    public float sample(double partialTick) {
        double delta = position - target;
        double value = target + (delta + (velocity + rate * delta) * partialTick) * Math.exp(-rate * partialTick);
        if (value < .0001) return 0;
        if (value > .9999) return 1;
        return (float) value;
    }

    public void reset() {
        position = velocity = target = rate = 0;
    }
}
