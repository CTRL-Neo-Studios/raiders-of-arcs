package dev.ctrlneo.ctrlmotion.api.client;

import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.animation.controller.AzAnimationController;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.controller.AzBoneMask;
import mod.azure.azurelib.common.animation.dispatch.AzDispatchSide;
import mod.azure.azurelib.common.animation.dispatch.command.sequence.AzSequence;

/**
 * One AzureLib layer owned by one animator. Construct in evaluation order
 * during controller registration. All durations and playhead ages are ticks.
 */
public final class AnimationLayer<T> {
    private final AzAnimator<?, T> animator;
    private final AzAnimationController<T> controller;
    private long lastEvent;
    private boolean receivedEvent;

    public AnimationLayer(AzAnimator<?, T> animator, AzAnimationControllerContainer<T> controllers, String id) {
        if (id.isBlank() || controllers.getOrNull(id) != null)
            throw new IllegalArgumentException("Invalid or duplicate layer ID: " + id);
        this.animator = animator;
        controller = AzAnimationController.builder(animator, id).setTransitionLength(0).build();
        controllers.add(controller);
    }

    public void weight(double weight) {
        controller.setWeight(weight);
    }

    public void mask(AzBoneMask mask) {
        controller.setBoneMask(mask);
    }

    public float activeWeight() {
        return controller.stateMachine().isStopped() ? 0 : (float) controller.weight();
    }

    /** First requested clip, available even before AzureLib samples its first frame. */
    public String sequenceStart() {
        var sequence = controller.currentSequence();
        return sequence == null || sequence.stages().isEmpty() ? "" : sequence.stages().getFirst().name();
    }

    /** Keep a running loop's phase when its weight goes to zero. Missing clips are optional. */
    public void loop(T item, String clip, float weight) {
        weight(weight);
        if (weight > 0 && controller.currentAnimation() == null && animator.getAnimation(item, clip) != null) {
            controller.run(AzDispatchSide.CLIENT, AzSequence.create().loop(clip).toAnimationSequence());
        }
    }

    /** Ignore repeated render passes for an event and events older than their clip. */
    public void playOnce(T item, String clip, long event, double age) {
        if (receivedEvent && lastEvent == event) return;
        receivedEvent = true;
        lastEvent = event;
        var animation = animator.getAnimation(item, clip);
        if (animation != null && age >= 0 && age < animation.length()) {
            controller.run(AzDispatchSide.CLIENT, AzSequence.create().play(clip).toAnimationSequence());
        }
    }

    public double fadeIn(double duration) {
        return ease(controller.currentAnimation() == null ? 0 : controller.sampleTick(), duration);
    }

    public double fadeOut(double duration) {
        var playing = controller.currentAnimation();
        return playing == null ? 1 : ease(playing.animation().length() - controller.sampleTick(), duration);
    }

    private static double ease(double ticks, double duration) {
        if (duration <= 0) return 1;
        double t = Math.clamp(ticks / duration, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
