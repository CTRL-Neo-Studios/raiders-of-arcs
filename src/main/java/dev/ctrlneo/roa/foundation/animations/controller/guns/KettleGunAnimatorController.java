package dev.ctrlneo.roa.foundation.animations.controller.guns;

import dev.ctrlneo.roa.foundation.animations.controller.GunAnimatorController;

/** Clip lengths in kettle.animation.json, excluding the separate in/out transitions. */
public class KettleGunAnimatorController extends GunAnimatorController {
    
    @Override
    protected AnimationDurations getAnimationDurations() {
        return new AnimationDurations(
            0.15f,     // fire
            0.15f,     // aimFire
            6f,        // reload
            0.35f      // visual draw and settle, independent of the ready time
        );
    }
}

