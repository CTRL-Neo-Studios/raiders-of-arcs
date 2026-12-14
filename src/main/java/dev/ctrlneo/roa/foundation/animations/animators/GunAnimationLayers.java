package dev.ctrlneo.roa.foundation.animations.animators;

import mod.azure.azurelib.common.animation.AzAnimator;
import dev.ctrlneo.ctrlmotion.api.client.AnimationLayer;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.controller.AzBoneMask;

/** One set per animator. Later controllers override the channels they actually key. */
final class GunAnimationLayers<T> {
    private static final AzBoneMask DETAILS = AzBoneMask.only("trigger", "blowback_slider");
    private final AnimationLayer<T> idle, sprint, aim, draw, fire, action;

    GunAnimationLayers(AzAnimator<?, T> animator, AzAnimationControllerContainer<T> controllers) {
        idle = new AnimationLayer<>(animator, controllers, "idle");
        sprint = new AnimationLayer<>(animator, controllers, "sprint");
        aim = new AnimationLayer<>(animator, controllers, "aim");
        draw = new AnimationLayer<>(animator, controllers, "draw");
        fire = new AnimationLayer<>(animator, controllers, "fire_controller");
        action = new AnimationLayer<>(animator, controllers, "base_controller");
    }

    void pose(T stack, float sprintWeight, float aimWeight, boolean firstPerson, double fadeTicks) {
        idle.loop(stack, "weapon.idle", 1);
        sprint.loop(stack, "weapon.sprinting", sprintWeight);
        aim.loop(stack, "weapon.aim", aimWeight);
        draw.weight((1 - aimWeight) * (1 - sprintWeight) * draw.fadeOut(fadeTicks));
        // Keep the authored detail tracks but let the procedural transform move
        // the first-person model. Third-person playback keeps the full clip.
        fire.mask(firstPerson ? DETAILS : AzBoneMask.ALL);

        action.weight(switch (action.sequenceStart()) {
            case "weapon.reload.in" -> action.fadeIn(fadeTicks);
            case "weapon.reload.out" -> action.fadeOut(fadeTicks);
            default -> 1;
        });
    }

    float reloadWeight() {
        return action.activeWeight();
    }

    void draw(T stack, long id, long age) {
        // Zero means the local player has not yet selected an item.
        if (id != 0) draw.playOnce(stack, "weapon.unholster", id, age);
    }
}
