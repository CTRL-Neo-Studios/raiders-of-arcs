package dev.ctrlneo.ctrlmotion.api.client;

import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import mod.azure.azurelib.common.animation.AzAnimationTimer;
import mod.azure.azurelib.common.animation.AzAnimatorConfig;

/** Drive an AzureLib clock from the same fractional game tick as the sampled view. */
public final class FrameAnimationTimer extends AzAnimationTimer {
    private double origin = Double.NaN;
    private double elapsed;

    public FrameAnimationTimer(AzAnimatorConfig config) {
        super(config);
    }

    public void sample(MotionFrame.Time time) {
        if (Double.isNaN(origin)) origin = time.now() - super.getAnimTime();
        elapsed = Math.max(elapsed, time.now() - origin);
    }

    @Override public void tick() {
        // Ordinary draws (e.g. an independent offhand) can still use AzureLib's default clock.
        if (Double.isNaN(origin)) super.tick();
    }

    @Override public double getAnimTime() {
        return Double.isNaN(origin) ? super.getAnimTime() : elapsed;
    }
}
