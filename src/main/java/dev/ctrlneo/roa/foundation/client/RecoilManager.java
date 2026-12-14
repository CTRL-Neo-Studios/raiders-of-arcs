package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.ImpulseTrack;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.items.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/** Each accepted event adds an independent impulse to two different curves. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class RecoilManager {
    private static final ImpulseTrack track = new ImpulseTrack();
    private static LocalPlayer owner;
    private static float appliedPitch, appliedYaw;
    private static float itemPitch, itemYaw;

    private RecoilManager() {}

    public static void addRecoil(float pitch, float yaw) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || !(player.getMainHandItem().getItem() instanceof GunItem)) return;
        if (owner != player) reset();
        owner = player;
        float fraction = mc.getTimer().getGameTimeDeltaPartialTick(true);
        float scale = 70f / mc.options.fov().get() * (1 - .5f * AdsStateManager.weight(fraction));
        var config = RoaConfig.CLIENT;
        var timing = new ImpulseTrack.Timing(config.kickRiseSeconds.get() * 20, config.kickReturnSeconds.get() * 20,
                config.itemKickRiseSeconds.get() * 20, config.itemKickReturnSeconds.get() * 20);
        track.add((double) player.tickCount + fraction, timing, pitch * scale, yaw * scale);
    }

    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre event) {
        if (owner == null) return;
        var mc = Minecraft.getInstance();
        if (owner != mc.player) {
            reset();
            return;
        }
        if (mc.isPaused()) return;
        double time = (double) owner.tickCount + event.getPartialTick().getGameTimeDeltaPartialTick(true);
        var sample = track.sample(time, RoaConfig.CLIENT.itemKick.get());
        float pitch = sample.cameraPitch(), yaw = sample.cameraYaw();
        itemPitch = sample.itemPitch();
        itemYaw = sample.itemYaw();
        // Apply only the change in the parent view angle. Mouse input and the
        // authored roa_camera child remain independent of this layer.
        float before = owner.getXRot();
        float after = Mth.clamp(before + (pitch - appliedPitch), -90f, 90f);
        // Shift both endpoints like vanilla mouse input. Interpolating an
        // already frame-sampled delta a second time causes a step every tick.
        owner.xRotO = Mth.clamp(owner.xRotO + (after - before), -90f, 90f);
        owner.yRotO += yaw - appliedYaw;
        owner.setXRot(after);
        owner.setYRot(owner.getYRot() + (yaw - appliedYaw));
        appliedPitch += after - before;
        appliedYaw = yaw;
        if (track.isEmpty()) reset();
    }

    public static float itemPitch() { return itemPitch; }
    public static float itemYaw() { return itemYaw; }

    // A slot change hides the old item immediately. Let the camera finish
    // recovering so the view isn't stranded at the last sampled angle.
    static void releaseItem() {
        track.releaseItem();
        itemPitch = itemYaw = 0;
    }

    private static void reset() {
        track.reset();
        owner = null;
        appliedPitch = appliedYaw = itemPitch = itemYaw = 0;
    }
}
