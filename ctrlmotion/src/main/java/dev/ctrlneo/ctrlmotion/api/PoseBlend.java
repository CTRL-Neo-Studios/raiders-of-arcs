package dev.ctrlneo.ctrlmotion.api;

/** Critically damped step. Reversing changes the target and preserves velocity. */
public final class PoseBlend {
    private double position, velocity, target, rate;

    private RigProfile.Curve curve = RigProfile.Curve.LINEAR;

    public void advance(double elapsedTicks, boolean active, double durationSeconds) {
        advance(elapsedTicks, active, durationSeconds, RigProfile.Curve.LINEAR);
    }

    public void advance(double elapsedTicks, boolean active, double durationSeconds, RigProfile.Curve nextCurve) {
        double delta = position - target;
        double slope = velocity + rate * delta;
        double decay = Math.exp(-rate * elapsedTicks);
        position = target + (delta + slope * elapsedTicks) * decay;
        velocity = (velocity - slope * rate * elapsedTicks) * decay;
        // Changing easing must preserve the visible weight. Convert through the old curve,
        // invert the new curve and apply the chain rule to the incoming velocity.
        if (curve != nextCurve) {
            double weight = curve.apply(position);
            if (curve == RigProfile.Curve.SMOOTHSTEP) velocity *= 6 * position * (1 - position);
            if (nextCurve == RigProfile.Curve.SMOOTHSTEP && weight > 1e-12 && weight < 1 - 1e-12) {
                position = .5 - Math.sin(Math.asin(1 - 2 * weight) / 3);
                velocity /= 6 * position * (1 - position);
            } else {
                position = weight;
                if (weight <= 1e-12 || weight >= 1 - 1e-12) velocity = 0;
            }
            curve = nextCurve;
        }
        target = active ? 1 : 0;
        // A step from rest covers 98% of the distance in the configured time.
        rate = 5.834 / Math.max(.5, durationSeconds * 20);
        // An extreme fast-to-slow reversal can otherwise carry the spring outside [0,1]
        // for seconds. The free velocity term peaks at 1 / (e * rate).
        velocity = Math.clamp(velocity, -rate * position * (active ? Math.E : 1),
                rate * (1 - position) * (active ? 1 : Math.E));
    }

    /** Read-only evaluation, safe for repeated hand, FOV and camera passes. */
    public float sample(double partialTick) {
        double delta = position - target;
        double value = target + (delta + (velocity + rate * delta) * partialTick) * Math.exp(-rate * partialTick);
        if (value < .0001) return 0;
        if (value > .9999) return 1;
        return (float) curve.apply((float) value);
    }

    public void reset() {
        position = velocity = target = rate = 0;
        curve = RigProfile.Curve.LINEAR;
    }
}
