package dev.ctrlneo.ctrlmotion.api.client;

import dev.ctrlneo.ctrlmotion.api.AnimationEvents;
import dev.ctrlneo.ctrlmotion.api.MarkerTimeline;
import dev.ctrlneo.ctrlmotion.api.MotionDiagnostics;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.animation.controller.AzAnimationController;
import mod.azure.azurelib.common.animation.controller.AzAnimationControllerContainer;
import mod.azure.azurelib.common.animation.controller.AzBoneMask;
import mod.azure.azurelib.common.animation.dispatch.AzDispatchSide;
import mod.azure.azurelib.common.animation.dispatch.command.sequence.AzSequence;
import mod.azure.azurelib.common.animation.play_behavior.AzPlayBehaviors;
import mod.azure.azurelib.common.model.AzBakedModel;

/**
 * One AzureLib layer owned by one animator. Construct in evaluation order
 * during controller registration. All durations and playhead ages are ticks.
 */
public final class AnimationLayer<T> {
    private final AzAnimator<?, T> animator;
    private final AzAnimationController<T> controller;
    private AzBakedModel boundModel;
    private long lastEvent;
    private long playingEvent;
    private boolean receivedEvent;
    private boolean looping;
    private boolean atEnd;

    /** Read after animation evaluation. Natural completion includes the final marker interval. */
    public MarkerTimeline.Playhead playhead(String role) {
        var current = controller.currentAnimation();
        if (current == null || (!looping && !receivedEvent)) return null;
        String clip = current.animation().name();
        double length = current.animation().length();
        double tick = atEnd ? length : controller.sampleTick();
        if (controller.stateMachine().isStopped() && tick < length) return null;
        return new MarkerTimeline.Playhead(role, clip, looping ? 0 : playingEvent, tick, looping, controller.weight() > 0);
    }

    public AnimationLayer(AzAnimator<?, T> animator, AzAnimationControllerContainer<T> controllers, String id) {
        if (id.isBlank() || controllers.getOrNull(id) != null)
            throw new IllegalArgumentException("Invalid or duplicate layer ID: " + id);
        this.animator = animator;
        controller = AzAnimationController.builder(animator, id).setTransitionLength(0).build();
        controllers.add(controller);
        animator.addUpdateHook((item, partialTick) -> {
            // AzureLib 3.2.11 reuses per-name queues even after setActiveModel.
            // A queued bone belongs to one model copy, including on server-dispatched layers.
            var model = animator.context().boneCache().getBakedModel();
            if (model != boundModel) {
                controller.boneAnimationQueueCache().clear();
                boundModel = model;
            }
        });
    }

    /** Opt-in inspection of the existing controller, including layers that have never played. */
    public MotionDiagnostics.Layer inspect(T item, RigProfile.Layer spec) {
        var current = controller.currentAnimation();
        boolean stopped = current == null || controller.stateMachine().isStopped();
        var clip = stopped ? animator.getAnimation(item, spec.clip()) : current.animation();
        String status = clip == null ? (spec.optional() ? "absent" : "missing") : stopped ? "stopped"
                : controller.weight() <= 0 ? "muted" : looping ? "loop" : atEnd ? "held" : "playing";
        return new MotionDiagnostics.Layer(spec.role(), clip == null ? spec.clip() : clip.name(), status,
                stopped ? 0 : activeWeight(), stopped ? 0 : controller.sampleTick(), clip == null ? 0 : clip.length());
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

    /**
     * Sample a clip from an external clock. Start directly at the requested frame
     * and hold the end until the host selects another phase or stops this layer.
     * A new event may reuse the same clip, including on consecutive frames.
     */
    public void sampleAt(T item, String clip, long event, double elapsed, double duration, double weight) {
        var animation = animator.getAnimation(item, clip);
        if (animation == null || !(animation.length() > 0) || !(duration > 0)
                || !Double.isFinite(duration) || !Double.isFinite(elapsed)) {
            stop();
            return;
        }

        looping = false;
        atEnd = elapsed >= duration;
        double speed = animation.length() / duration;
        double sample = Math.clamp(elapsed * speed, 0, Math.nextDown(animation.length()));
        if (!receivedEvent || lastEvent != event || controller.stateMachine().isStopped()
                || !clip.equals(sequenceStart()) || (controller.currentAnimation() != null
                && controller.currentAnimation().animation() != animation)) {
            // AzureLib coalesces identical sequences unless the previous run has stopped.
            if (!controller.stateMachine().isStopped()) controller.stateMachine().stop();
            var sequence = AzSequence.create().then(clip, AzPlayBehaviors.HOLD_ON_LAST_FRAME,
                    properties -> properties.withAnimationSpeed(speed).withStartTickOffset(sample));
            controller.run(AzDispatchSide.CLIENT, sequence.toAnimationSequence());
            receivedEvent = true;
            playingEvent = lastEvent = event;
        } else {
            controller.controllerTimer().seek(sample);
        }
        weight(weight);
    }

    public void stop() {
        if (!controller.stateMachine().isStopped()) controller.stateMachine().stop();
        weight(0);
        receivedEvent = looping = atEnd = false;
    }

    /** First requested clip, available even before AzureLib samples its first frame. */
    public String sequenceStart() {
        var sequence = controller.currentSequence();
        return sequence == null || sequence.stages().isEmpty() ? "" : sequence.stages().getFirst().name();
    }

    /** Keep a running loop's phase when its weight goes to zero. Missing clips are optional. */
    public void loop(T item, String clip, float weight) {
        looping = true;
        atEnd = false;
        weight(weight);
        var playing = controller.currentAnimation();
        if (playing == null && weight <= 0) return;
        var animation = animator.getAnimation(item, clip);
        if (playing != null && playing.animation() != animation) {
            // A resource reload can replace the clip while keeping the animator alive.
            controller.stateMachine().stop();
            controller.setCurrentAnimation(null);
        }
        if (weight > 0 && controller.currentAnimation() == null && animation != null) {
            controller.run(AzDispatchSide.CLIENT, AzSequence.create().loop(clip).toAnimationSequence());
        }
    }

    public void playOnce(T item, String clip, AnimationEvents.Event<?, ?> event, double now) {
        if (event != null) playOnce(item, clip, event.sequence(), event.age(now));
    }

    /** Ignore repeated render passes for an event and events older than their clip. */
    public void playOnce(T item, String clip, long event, double age) {
        if (!(age >= 0) || receivedEvent && lastEvent == event) return;
        receivedEvent = true;
        lastEvent = event;
        var animation = animator.getAnimation(item, clip);
        if (animation != null && age < animation.length()) {
            looping = atEnd = false;
            playingEvent = event;
            if (!controller.stateMachine().isStopped()) controller.stateMachine().stop();
            var sequence = AzSequence.create().then(clip, AzPlayBehaviors.PLAY_ONCE,
                    properties -> properties.withStartTickOffset(age));
            controller.run(AzDispatchSide.CLIENT, sequence.toAnimationSequence());
        }
    }

    public double fadeIn(double duration) {
        return ease(controller.currentAnimation() == null ? 0 : controller.sampleTick(), duration);
    }

    public double fadeOut(double duration) {
        var playing = controller.currentAnimation();
        return playing == null ? 1 : ease(playing.animation().length() - controller.sampleTick(), duration);
    }

    public double fadeOut(double duration, RigProfile.Transition transition) {
        return fadeOut(duration, transition.curve() == null ? RigProfile.Curve.LINEAR : transition.curve());
    }

    public double fadeOut(double duration, RigProfile.Curve curve) {
        var playing = controller.currentAnimation();
        return playing == null || duration <= 0 ? 1 :
                curve.apply((playing.animation().length() - controller.sampleTick()) / duration);
    }

    public static double ease(double ticks, double duration) {
        if (duration <= 0) return 1;
        double t = Math.clamp(ticks / duration, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
