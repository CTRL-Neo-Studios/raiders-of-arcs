package dev.ctrlneo.roa.foundation.animations.controller;

import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.animations.controller.core.AnimationCommand;
import dev.ctrlneo.roa.foundation.animations.controller.core.AnimationState;
import dev.ctrlneo.roa.foundation.animations.controller.core.AnimationTransition;
import dev.ctrlneo.roa.foundation.client.AdsStateManager;
import dev.ctrlneo.roa.foundation.data.components.GunStateComponent;
import mod.azure.azurelib.common.animation.play_behavior.AzPlayBehaviors;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Base animator controller for guns with standard states:
 * IDLE, AIM, SPRINT, FIRE, AIM_FIRE, RELOAD
 * 
 * Extend this class to customize animation durations and add custom states.
 */
public class GunAnimatorController extends AnimatorController {
    
    // Standard gun states
    protected final AnimationState IDLE;
    protected final AnimationState AIM;
    protected final AnimationState SPRINT;
    protected final AnimationState FIRE;
    protected final AnimationState AIM_FIRE;
    protected final AnimationState RELOAD;
    protected final AnimationState UNHOLSTER;
    
    // Transition animations (in/out)
    protected final AnimationState AIM_IN;
    protected final AnimationState AIM_OUT;
    protected final AnimationState SPRINT_IN;
    protected final AnimationState SPRINT_OUT;
    protected final AnimationState RELOAD_IN;
    protected final AnimationState RELOAD_OUT;
    
    // Transitions
    protected final AnimationTransition[] transitions;
    
    /**
     * Constructor with default animation durations.
     * Override getAnimationDurations() to customize per gun.
     */
    public GunAnimatorController() {
        AnimationDurations durations = getAnimationDurations();
        
        // Initialize states with durations (in seconds) and AzureLib play behaviors
        this.IDLE = new AnimationState("IDLE", "weapon.idle", AzPlayBehaviors.LOOP, 0);
        this.AIM = new AnimationState("AIM", "weapon.aim", AzPlayBehaviors.LOOP, 0);
        this.SPRINT = new AnimationState("SPRINT", "weapon.sprinting", AzPlayBehaviors.LOOP, 0);
        this.FIRE = new AnimationState("FIRE", "weapon.fire", AzPlayBehaviors.HOLD_ON_LAST_FRAME, durations.fireSeconds);
        this.AIM_FIRE = new AnimationState("AIM_FIRE", "weapon.aim_fire", AzPlayBehaviors.HOLD_ON_LAST_FRAME, durations.aimFireSeconds);
        this.RELOAD = new AnimationState("RELOAD", "weapon.reload", AzPlayBehaviors.HOLD_ON_LAST_FRAME, durations.reloadSeconds);
        this.UNHOLSTER = new AnimationState("UNHOLSTER", "weapon.unholster", AzPlayBehaviors.HOLD_ON_LAST_FRAME, durations.unholsterSeconds);
        
        // Transition animations (all 0.2 seconds, HOLD_ON_LAST_FRAME)
        this.AIM_IN = new AnimationState("AIM_IN", "weapon.aim.in", AzPlayBehaviors.HOLD_ON_LAST_FRAME, 0.2f);
        this.AIM_OUT = new AnimationState("AIM_OUT", "weapon.aim.out", AzPlayBehaviors.HOLD_ON_LAST_FRAME, 0.2f);
        this.SPRINT_IN = new AnimationState("SPRINT_IN", "weapon.sprinting.in", AzPlayBehaviors.HOLD_ON_LAST_FRAME, 0.2f);
        this.SPRINT_OUT = new AnimationState("SPRINT_OUT", "weapon.sprinting.out", AzPlayBehaviors.HOLD_ON_LAST_FRAME, 0.2f);
        this.RELOAD_IN = new AnimationState("RELOAD_IN", "weapon.reload.in", AzPlayBehaviors.HOLD_ON_LAST_FRAME, 0.2f);
        this.RELOAD_OUT = new AnimationState("RELOAD_OUT", "weapon.reload.out", AzPlayBehaviors.HOLD_ON_LAST_FRAME, 0.2f);
        
        // Define transitions (order matters - first match wins!)
        this.transitions = new AnimationTransition[] {
            // Unholster has highest priority - plays when gun is first drawn
            new AnimationTransition(IDLE, UNHOLSTER, this::isUnholstering),
            new AnimationTransition(AIM, UNHOLSTER, this::isUnholstering),
            new AnimationTransition(SPRINT, UNHOLSTER, this::isUnholstering),
            
            // Timed clips finish in getStateAfterPlayOnce. Only loops have input transitions.
            new AnimationTransition(IDLE, AIM_IN, this::isAiming),
            new AnimationTransition(IDLE, SPRINT_IN, this::isSprinting),
            new AnimationTransition(AIM, AIM_OUT, (p, i) -> !isAiming(p, i)),
            new AnimationTransition(SPRINT, SPRINT_OUT, (p, i) -> !isSprinting(p, i) || isAiming(p, i))
        };
    }

    @Override
    public AnimationCommand update(LocalPlayer player, ItemStack itemStack) {
        // GunItem already sends all three reload clips. Mirror accepted reloads without
        // sending another command that would restart a clip on the server.
        GunStateComponent state = itemStack.get(RoaDataComponents.GUN_STATE.get());
        if (state != null && state.isReloading()) {
            AnimationState phase = player.level().getGameTime() < state.reloadStartTime() ? RELOAD_IN : RELOAD;
            if (currentState != phase) forceState(phase, player);
            return null;
        }
        if (currentState == RELOAD_IN || currentState == RELOAD) {
            forceState(RELOAD_OUT, player);
            return null;
        }
        return super.update(player, itemStack);
    }

    @Override
    protected AnimationState getDefaultState() {
        return IDLE;
    }
    
    @Override
    protected AnimationTransition[] getTransitions() {
        return transitions;
    }
    
    @Override
    protected AnimationState getStateAfterPlayOnce(LocalPlayer player, ItemStack itemStack) {
        if (currentState == AIM_IN || currentState == AIM_FIRE) {
            return isAiming(player, itemStack) ? AIM : AIM_OUT;
        }
        if (currentState == SPRINT_IN) {
            return isSprinting(player, itemStack) && !isAiming(player, itemStack) ? SPRINT : SPRINT_OUT;
        }

        // The remaining clips end at the idle pose. Start the next motion there.
        if (isAiming(player, itemStack)) return AIM_IN;
        if (isSprinting(player, itemStack)) return SPRINT_IN;
        return IDLE;
    }

    /**
     * Get the FIRE state for triggering fire animation.
     */
    public AnimationState getFireState(boolean isAiming) {
        return isAiming ? AIM_FIRE : FIRE;
    }
    
    /**
     * Get the RELOAD_IN transition state (entrance animation for reload).
     */
    public AnimationState getReloadInState() {
        return RELOAD_IN;
    }
    
    /**
     * Get the RELOAD_OUT transition state (exit animation for reload).
     */
    public AnimationState getReloadOutState() {
        return RELOAD_OUT;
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
            AzPlayBehaviors.HOLD_ON_LAST_FRAME,
            durations.reloadSeconds
        );
    }
    
    // ========== CONDITION METHODS ==========
    
    protected boolean isAiming(LocalPlayer player, ItemStack itemStack) {
        return AdsStateManager.isPlayerAiming();
    }
    
    protected boolean isSprinting(LocalPlayer player, ItemStack itemStack) {
        // Only sprint animation if sprinting AND on ground
        return player.isSprinting() && player.onGround();
    }
    
    protected boolean isUnholstering(LocalPlayer player, ItemStack itemStack) {
        GunStateComponent state = itemStack.get(RoaDataComponents.GUN_STATE.get());
        return state != null && state.isUnholstering();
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
     * Get the UNHOLSTER state for triggering unholster animation.
     */
    public AnimationState getUnholsterState() {
        return UNHOLSTER;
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

