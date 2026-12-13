package dev.ctrlneo.roa.foundation.animations.animators;

import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.animation.controller.AzAnimationController;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.dispatch.AzDispatchSide;
import mod.azure.azurelib.common.animation.dispatch.command.sequence.AzSequence;

/** One set per animator. Later controllers override the channels they actually key. */
final class GunAnimationLayers<T> {
    private final AzAnimator<?, T> animator;
    private final AzAnimationController<T> idle, sprint, aim, draw;
    private long lastDraw;

    GunAnimationLayers(AzAnimator<?, T> animator, AzAnimationControllerContainer<T> controllers) {
        this.animator = animator;
        idle = layer("idle");
        sprint = layer("sprint");
        aim = layer("aim");
        draw = layer("draw");
        // Only accepted actions use base_controller. Inputs cannot restart them.
        controllers.add(idle, sprint, aim, draw, layer("base_controller"));
    }

    private AzAnimationController<T> layer(String name) {
        return AzAnimationController.builder(animator, name).setTransitionLength(0).build();
    }

    void pose(T stack, float sprintWeight, float aimWeight) {
        loop(stack, idle, "weapon.idle", 1);
        loop(stack, sprint, "weapon.sprinting", sprintWeight);
        loop(stack, aim, "weapon.aim", aimWeight);
        draw.setWeight((1 - aimWeight) * (1 - sprintWeight));
    }

    private void loop(T stack, AzAnimationController<T> layer, String clip, float weight) {
        layer.setWeight(weight);
        if (weight > 0 && layer.currentAnimation() == null && animator.getAnimation(stack, clip) != null) {
            layer.run(AzDispatchSide.CLIENT, AzSequence.create().loop(clip).toAnimationSequence());
        }
    }

    void draw(T stack, long id, long age) {
        if (lastDraw == id) return;
        lastDraw = id;
        var clip = animator.getAnimation(stack, "weapon.unholster");
        if (clip != null && age >= 0 && age < clip.length()) {
            draw.run(AzDispatchSide.CLIENT, AzSequence.create().play("weapon.unholster").toAnimationSequence());
        }
    }
}
