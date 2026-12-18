package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.ctrlmotion.api.client.CameraTrack;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.client.renderer.GunItemRenderer;
import dev.ctrlneo.roa.foundation.utils.GunUtils;
import mod.azure.azurelib.common.render.item.AzItemRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Evaluate the selected pose before the world camera, FOV and hand passes read it. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class ItemCameraMotion {
    private static long frameId;
    private static MotionFrame<GunPlayback.Pose> applied;

    static void reset() { applied = null; }

    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre event) {
        applied = null;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || mc.level == null) return;
        float fraction = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        var state = GunAnimationStateManager.current();
        if (state == null) {
            // The old camera impulse can outlive the old item.
            RecoilManager.sample(player, (double) player.tickCount + fraction);
            return;
        }
        var source = GunAnimationStateManager.selected().key();
        var frame = state.frames.sample(++frameId, player.tickCount, fraction, time -> {
            float aim = state.aimWeight(time.partialTick());
            float sprint = state.sprintWeight(time.partialTick());
            state.events().dispatch(time.now(), action -> {
                if (action.payload() != null) RecoilManager.add(player, action.tick(), aim, action.payload());
            });
            var impulse = RecoilManager.sample(player, time.now());
            var stack = player.getMainHandItem();
            var stats = GunUtils.getEffectiveStats(stack);
            double zoom = MotionFrame.zoom(stats == null ? 1 : stats.fovZoomMultiplier(), aim);
            if (mc.getCameraEntity() == player && mc.options.getCameraType().isFirstPerson()
                    && !mc.options.hideGui && !player.isSpectator() && !player.isSleeping()
                    && AzItemRendererRegistry.getOrNull(stack.getItem()) instanceof GunItemRenderer renderer) {
                var animator = renderer.sample(player, stack, source.view(), time);
                if (animator != null) {
                    var camera = animator.camera(RoaConfig.CLIENT.cameraMotion.get().floatValue());
                    var sample = new MotionFrame<>(time, new GunPlayback.Pose(aim, sprint, animator.reloadWeight()),
                            camera, zoom, impulse, animator.sockets(), animator.markers(state.markers));
                    AnimationDebug.capture(sample, animator, stack, state);
                    return sample;
                }
            }
            AnimationDebug.reset();
            state.markers.suspend();
            return new MotionFrame<>(time, new GunPlayback.Pose(aim, sprint, 0), MotionFrame.Rotation.ZERO, zoom, impulse);
        });
        state.effects().update(frame, player.getMainHandItem());
        GunAnimationStateManager.markers.publish(source, frame);
    }

    @SubscribeEvent
    public static void afterLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            var active = GunAnimationStateManager.current();
            if (active != null) active.effects().renderShells(event.getPoseStack(), event.getCamera().getPosition());
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var state = GunAnimationStateManager.current();
        if (state != null) state.effects().world(event.getProjectionMatrix(), event.getModelViewMatrix());
    }

    @SubscribeEvent
    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        if (event.getCamera().getEntity() != mc.player || !mc.options.getCameraType().isFirstPerson()) return;
        applied = GunAnimationStateManager.frame();
        if (applied == null) return;
        var rotation = applied.camera();
        event.setPitch(event.getPitch() + rotation.pitch());
        event.setYaw(event.getYaw() + rotation.yaw());
        event.setRoll(event.getRoll() + rotation.roll());
    }

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && applied != null && applied == GunAnimationStateManager.frame())
            CameraTrack.applyToHand(event.getPoseStack(), applied.camera());
    }
}
