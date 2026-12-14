package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.PoseBlend;

public final class AdsStateManager {
    private static final PoseBlend blend = new PoseBlend();
    private static boolean aiming;
    private static float seconds = .2f;

    private AdsStateManager() {}

    public static boolean isPlayerAiming() {
        return aiming;
    }

    public static void setAiming(boolean active) {
        aiming = active;
    }

    public static void setTransitionSpeed(float durationSeconds) {
        seconds = durationSeconds;
    }

    public static void updateAdsProgress() {
        blend.advance(1, aiming, seconds);
    }

    public static float weight(float partialTick) {
        return blend.sample(partialTick);
    }

    public static void reset() {
        aiming = false;
        blend.reset();
        seconds = .2f;
    }
}
