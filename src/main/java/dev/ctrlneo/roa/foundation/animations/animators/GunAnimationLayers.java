package dev.ctrlneo.roa.foundation.animations.animators;

import dev.ctrlneo.ctrlmotion.api.client.AnimationLayer;
import dev.ctrlneo.roa.foundation.animations.controller.GunAnimatorController;
import dev.ctrlneo.roa.foundation.data.components.GunReloadComponent;
import dev.ctrlneo.roa.foundation.data.components.GunStateComponent;
import dev.ctrlneo.roa.foundation.data.structures.ReloadType;
import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.controller.AzBoneMask;

/** One set per animator. Later controllers override the channels they actually key. */
final class GunAnimationLayers<T> {
    private static final AzBoneMask DETAILS = AzBoneMask.only("trigger", "blowback_slider");
    private final AnimationLayer<T> idle, sprint, aim, draw, fire, action;

    private long lastStart;
    private boolean lastActive;
    private int lastRounds;
    private double lastAge;
    private String mainClip;
    private long clipStart;
    private double poseAge;
    private double poseWeight;

    GunAnimationLayers(AzAnimator<?, T> animator, AzAnimationControllerContainer<T> controllers) {
        idle = new AnimationLayer<>(animator, controllers, "idle");
        sprint = new AnimationLayer<>(animator, controllers, "sprint");
        aim = new AnimationLayer<>(animator, controllers, "aim");
        draw = new AnimationLayer<>(animator, controllers, "draw");
        fire = new AnimationLayer<>(animator, controllers, "fire_controller");
        action = new AnimationLayer<>(animator, controllers, "reload");
    }

    void pose(T stack, float sprintWeight, float aimWeight, boolean firstPerson, double fadeTicks) {
        idle.loop(stack, "weapon.idle", 1);
        sprint.loop(stack, "weapon.sprinting", sprintWeight);
        aim.loop(stack, "weapon.aim", aimWeight);
        draw.weight((1 - aimWeight) * (1 - sprintWeight) * draw.fadeOut(fadeTicks));
        // Keep the authored detail tracks but let the procedural transform move
        // the first-person model. Third-person playback keeps the full clip.
        fire.mask(firstPerson ? DETAILS : AzBoneMask.ALL);
    }

    float reloadWeight() {
        return action.activeWeight();
    }

    void hideReload() {
        action.weight(0);
    }

    void reload(T stack, GunAnimatorController profile, GunStateComponent state, GunReloadComponent config,
                double now, double fadeTicks) {
        long start = state.reloadStartTime();
        boolean active = state.isReloading();
        int rounds = state.currentSequenceRounds();
        double age = now - start;
        int duration = config.getReloadDurationTicks();
        if (lastActive == active && lastStart == start && lastRounds == rounds) {
            // A game time correction must not rewind the visible pose.
            age = Math.max(lastAge, age);
        } else {
            boolean sequential = config.reloadType() == ReloadType.SEQUENTIAL;
            // An interruption freezes the last visible sample, including a partial fade-in.
            boolean interrupted = !active && lastActive && start - lastStart < duration;
            if (active) {
                if (sequential && lastActive) age = Math.max(0, age);
                clipStart = start;
            } else if (!interrupted) {
                // Also works when the first observation is during the completion fade.
                clipStart = start - duration;
                poseAge = duration;
                poseWeight = 1;
            }
            if (!interrupted) {
                mainClip = (sequential ? profile.getReloadState(rounds) : profile.getReloadState()).getAnimationName();
            }
            lastActive = active;
            lastStart = start;
            lastRounds = rounds;
        }
        lastAge = age;

        if (active) {
            poseAge = Math.max(0, age);
            poseWeight = AnimationLayer.ease(age + GunReloadComponent.LEAD_IN_TICKS, fadeTicks);
            action.sampleAt(stack, mainClip, clipStart, poseAge, duration, poseWeight);
        } else if (start != 0 && fadeTicks > 0 && age >= -GunReloadComponent.LEAD_IN_TICKS && age < fadeTicks) {
            double remaining = AnimationLayer.ease(fadeTicks - age, fadeTicks);
            action.sampleAt(stack, mainClip, clipStart, poseAge, duration, poseWeight * remaining);
        } else {
            action.stop();
        }
    }

    void draw(T stack, long id, long age) {
        // Zero means the local player has not yet selected an item.
        if (id != 0) draw.playOnce(stack, "weapon.unholster", id, age);
    }
}
