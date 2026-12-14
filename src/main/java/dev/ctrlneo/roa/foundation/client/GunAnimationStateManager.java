package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.PoseBlend;

/** Local inputs only. The AzureLib animator owns each held item's clocks. */
public final class GunAnimationStateManager {
    private static final PoseBlend sprint = new PoseBlend();
    private static long drawId, drawTick;

    private GunAnimationStateManager() {}

    public static void draw(long tick) {
        reset();
        drawId++;
        drawTick = tick;
    }

    public static void tick(boolean sprinting, double durationSeconds) {
        sprint.advance(1, sprinting, durationSeconds);
    }

    public static float sprintWeight(float partialTick) {
        return sprint.sample(partialTick);
    }

    public static long drawId() {
        return drawId;
    }

    public static long drawTick() {
        return drawTick;
    }

    public static void reset() {
        sprint.reset();
    }
}
