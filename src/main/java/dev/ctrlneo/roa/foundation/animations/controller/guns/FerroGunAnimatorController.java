package dev.ctrlneo.roa.foundation.animations.controller.guns;

import dev.ctrlneo.roa.foundation.animations.controller.GunAnimatorController;

/**
 * Animator controller for the Rattler gun (automatic rifle).
 * Fast fire rate with quick animations.
 */
public class FerroGunAnimatorController extends GunAnimatorController {
    
    @Override
    protected AnimationDurations getAnimationDurations() {
        return new AnimationDurations(
            0.6f,  // fire
            2.5f,   // reload: 3.5 seconds
            0.55f    // unholster: 0.1 seconds (from gun stats)
        );
    }
}

