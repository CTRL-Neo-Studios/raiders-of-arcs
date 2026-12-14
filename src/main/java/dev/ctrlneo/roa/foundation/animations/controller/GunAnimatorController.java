package dev.ctrlneo.roa.foundation.animations.controller;

import dev.ctrlneo.roa.foundation.animations.controller.core.AnimationState;
import mod.azure.azurelib.common.animation.play_behavior.AzPlayBehaviors;

/** Immutable action definitions shared by stacks. All playback state lives on the client. */
public class GunAnimatorController {
    private final AnimationState FIRE, AIM_FIRE, RELOAD;

    public GunAnimatorController() {
        AnimationDurations durations = getAnimationDurations();
        FIRE = new AnimationState("FIRE", "weapon.fire", AzPlayBehaviors.PLAY_ONCE, durations.fireSeconds);
        AIM_FIRE = new AnimationState("AIM_FIRE", "weapon.aim_fire", AzPlayBehaviors.PLAY_ONCE, durations.aimFireSeconds);
        RELOAD = new AnimationState("RELOAD", "weapon.reload", AzPlayBehaviors.HOLD_ON_LAST_FRAME, durations.reloadSeconds);
    }

    /**
     * Get the FIRE state for triggering fire animation.
     */
    public AnimationState getFireState(boolean isAiming) {
        return isAiming ? AIM_FIRE : FIRE;
    }
    
    /**
     * Get the RELOAD state for triggering reload animation (one-shot reload).
     */
    public AnimationState getReloadState() {
        return RELOAD;
    }
    
    /**
     * Get the RELOAD state for triggering sequential reload animation.
     * For sequential reloads, the animation name is based on the round count.
     * Example: weapon.reload.3round, weapon.reload.2round, weapon.reload.1round
     * 
     * @param roundCount Number of rounds being loaded in this sequence
     * @return The appropriate reload animation state
     */
    public AnimationState getReloadState(int roundCount) {
        AnimationDurations durations = getAnimationDurations();
        String animationName = "weapon.reload." + roundCount + "round";
        
        // Create a dynamic animation state for this specific reload sequence
        return new AnimationState(
            "RELOAD_" + roundCount + "ROUND",
            animationName,
            AzPlayBehaviors.PLAY_ONCE,
            durations.reloadSeconds
        );
    }
    
    // ========== CUSTOMIZATION ==========
    
    /**
     * Override this method to customize animation durations for specific guns.
     * This is where you define how long each PLAY_ONCE animation lasts.
     * All durations are in SECONDS.
     */
    protected AnimationDurations getAnimationDurations() {
        return new AnimationDurations(
            0.5f,  // fire: 0.5 seconds
            0.5f,  // aimFire: 0.5 seconds
            5.0f,  // reload: 5 seconds
            0.5f   // unholster: 0.5 seconds
        );
    }
    
    /**
     * Data class to hold animation durations in SECONDS.
     */
    protected static class AnimationDurations {
        public final float fireSeconds;
        public final float aimFireSeconds;
        public final float reloadSeconds;
        public final float unholsterSeconds;
        
        /**
         * Create animation durations.
         * @param fireSeconds Duration of fire animation in seconds
         * @param aimFireSeconds Duration of aim-fire animation in seconds
         * @param reloadSeconds Duration of reload animation in seconds
         * @param unholsterSeconds Duration of unholster animation in seconds
         */
        public AnimationDurations(float fireSeconds, float aimFireSeconds, float reloadSeconds, float unholsterSeconds) {
            this.fireSeconds = fireSeconds;
            this.aimFireSeconds = aimFireSeconds;
            this.reloadSeconds = reloadSeconds;
            this.unholsterSeconds = unholsterSeconds;
        }
    }
}

