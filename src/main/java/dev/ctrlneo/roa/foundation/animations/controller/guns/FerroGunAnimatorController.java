package dev.ctrlneo.roa.foundation.animations.controller.guns;

import dev.ctrlneo.roa.foundation.animations.controller.GunAnimatorController;

/** The server maps Ferro's break-action clip onto the one-shot reload duration. */
public class FerroGunAnimatorController extends GunAnimatorController {
    
    @Override
    protected AnimationDurations getAnimationDurations() {
        return new AnimationDurations(
            0.6f,  // fire
            2.5f,  // reload
            0.55f  // unholster
        );
    }
}

