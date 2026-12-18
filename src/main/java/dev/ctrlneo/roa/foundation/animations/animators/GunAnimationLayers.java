package dev.ctrlneo.roa.foundation.animations.animators;

import dev.ctrlneo.ctrlmotion.api.AnimationEvents;
import dev.ctrlneo.ctrlmotion.api.MarkerTimeline;
import dev.ctrlneo.ctrlmotion.api.MotionDiagnostics;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.ctrlmotion.api.client.AnimationLayer;
import dev.ctrlneo.roa.foundation.animations.controller.GunAnimatorController;
import dev.ctrlneo.roa.foundation.client.GunBlend;
import dev.ctrlneo.roa.foundation.data.components.GunReloadComponent;
import dev.ctrlneo.roa.foundation.data.components.GunStateComponent;
import dev.ctrlneo.roa.foundation.data.structures.ReloadType;
import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.controller.AzBoneMask;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One set per animator. Later controllers override the channels they actually key. */
final class GunAnimationLayers<T> {
    private final Map<String, AnimationLayer<T>> layers = new LinkedHashMap<>();
    private final AnimationLayer<T> idle, sprint, aim, draw, fire, action;
    private final String idleClip, sprintClip, aimClip, drawClip, fireClip, reloadClip;
    private final RigProfile.Transition fade;
    private final GunBlend actionFade = new GunBlend("action", "client", RigProfile.Curve.SMOOTHSTEP, 0);

    private long lastStart;
    private boolean lastActive;
    private int lastRounds;
    private double lastAge;
    private String mainClip;
    private long clipStart;
    private double poseAge;
    private double poseWeight;

    GunAnimationLayers(AzAnimator<?, T> animator, AzAnimationControllerContainer<T> controllers, RigProfile profile) {
        for (var spec : profile.layers()) {
            String role = spec.role();
            var layer = new AnimationLayer<>(animator, controllers, role.equals("fire") ? "fire_controller" : role);
            if (!spec.mask().isEmpty()) layer.mask(AzBoneMask.only(spec.mask()));
            layers.put(role, layer);
        }
        idle = layers.get("idle");
        sprint = layers.get("sprint");
        aim = layers.get("aim");
        draw = layers.get("draw");
        fire = layers.get("fire");
        action = layers.get("reload");
        idleClip = profile.layer("idle").clip();
        sprintClip = profile.layer("sprint").clip();
        aimClip = profile.layer("aim").clip();
        drawClip = profile.layer("draw").clip();
        fireClip = profile.layer("fire").clip();
        reloadClip = profile.layer("reload").clip();
        fade = profile.transitions().getOrDefault("action", RigProfile.Transition.INHERIT);
    }

    void inspectFades(List<MotionDiagnostics.Blend> out) {
        actionFade.inspect(out);
    }

    void pose(T stack, float sprintWeight, float aimWeight, double fadeTicks) {
        actionFade.configure(fade, fadeTicks / 20, 1);
        idle.loop(stack, idleClip, 1);
        sprint.loop(stack, sprintClip, sprintWeight);
        aim.loop(stack, aimClip, aimWeight);
        draw.weight((1 - aimWeight) * (1 - sprintWeight) * draw.fadeOut(actionFade.seconds(false) * 20, actionFade.curve(false)));
    }

    List<MotionDiagnostics.Layer> inspect(T stack, RigProfile profile) {
        return profile.layers().stream().map(spec -> layers.get(spec.role()).inspect(stack, spec)).toList();
    }

    List<MarkerTimeline.Playhead> playheads() {
        var heads = new ArrayList<MarkerTimeline.Playhead>(layers.size());
        layers.forEach((role, layer) -> {
            var head = layer.playhead(role);
            if (head != null) heads.add(head);
        });
        return heads;
    }

    float reloadWeight() {
        return action.activeWeight();
    }

    float handFitWeight() {
        // Draw and reload own the wrists while playing. Reuse their fades, including interruptions.
        return (1 - draw.activeWeight()) * (1 - reloadWeight());
    }

    void hideReload() {
        action.weight(0);
    }

    void reload(T stack, GunAnimatorController profile, GunStateComponent state, GunReloadComponent config,
                double now, double fadeTicks) {
        actionFade.configure(fade, fadeTicks / 20, 1);
        double entryTicks = actionFade.seconds(true) * 20;
        double exitTicks = actionFade.seconds(false) * 20;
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
                mainClip = reloadClip.equals("weapon.reload")
                        ? (sequential ? profile.getReloadState(rounds) : profile.getReloadState()).getAnimationName()
                        : sequential ? reloadClip + "." + rounds + "round" : reloadClip;
            }
            lastActive = active;
            lastStart = start;
            lastRounds = rounds;
        }
        lastAge = age;

        if (active) {
            poseAge = Math.max(0, age);
            poseWeight = entryTicks == 0 ? 1 : actionFade.curve(true).apply((age + GunReloadComponent.LEAD_IN_TICKS) / entryTicks);
            action.sampleAt(stack, mainClip, clipStart, poseAge, duration, poseWeight);
        } else if (start != 0 && exitTicks > 0 && age >= -GunReloadComponent.LEAD_IN_TICKS && age < exitTicks) {
            double remaining = actionFade.curve(false).apply(1 - age / exitTicks);
            action.sampleAt(stack, mainClip, clipStart, poseAge, duration, poseWeight * remaining);
        } else {
            action.stop();
        }
    }

    void oneShots(T stack, AnimationEvents<String, ?> events, double now) {
        draw.playOnce(stack, drawClip, events.latest("draw"), now);
        fire.playOnce(stack, fireClip, events.latest("fire"), now);
    }
}
