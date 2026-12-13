package dev.ctrlneo.roa.foundation.client;

import net.minecraft.util.Mth;

/** Local inputs only. The AzureLib animator owns each held item's clocks. */
public final class GunAnimationStateManager {
    private static float sprint, previousSprint;
    private static long drawId, drawTick;

    private GunAnimationStateManager() {}

    public static void draw(long tick) {
        reset();
        drawId++;
        drawTick = tick;
    }

    public static void tick(boolean sprinting) {
        previousSprint = sprint;
        sprint = Mth.approach(sprint, sprinting ? 1f : 0f, .25f);
    }

    public static float sprintWeight(float partialTick) {
        return AdsStateManager.smoothstep(Mth.lerp(partialTick, previousSprint, sprint));
    }

    public static long drawId() {
        return drawId;
    }

    public static long drawTick() {
        return drawTick;
    }

    public static void reset() {
        sprint = previousSprint = 0;
    }
}
