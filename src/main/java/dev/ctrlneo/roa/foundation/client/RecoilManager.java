package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.ImpulseTrack;
import dev.ctrlneo.roa.RoaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/** Each accepted event adds an independent impulse to two different curves. */
public final class RecoilManager {
    private static final ImpulseTrack track = new ImpulseTrack();
    private static LocalPlayer owner;
    private static float appliedPitch, appliedYaw;
    private static final ImpulseTrack.Sample ZERO = new ImpulseTrack.Sample(0, 0, 0, 0);

    private RecoilManager() {}

    static void add(LocalPlayer player, double tick, float aim, GunPlayback.Kick kick) {
        if (owner != player) reset();
        owner = player;
        float scale = 70f / Minecraft.getInstance().options.fov().get() * (1 - .5f * aim);
        var config = RoaConfig.CLIENT;
        var timing = new ImpulseTrack.Timing(config.kickRiseSeconds.get() * 20, config.kickReturnSeconds.get() * 20,
                config.itemKickRiseSeconds.get() * 20, config.itemKickReturnSeconds.get() * 20);
        track.add(tick, timing, kick.pitch() * scale, kick.yaw() * scale);
    }

    static ImpulseTrack.Sample sample(LocalPlayer player, double now) {
        if (owner == null) return ZERO;
        if (owner != player) {
            reset();
            return ZERO;
        }
        var sample = track.sample(now, RoaConfig.CLIENT.itemKick.get());
        float pitch = sample.cameraPitch(), yaw = sample.cameraYaw();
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
        return sample;
    }

    // A slot change hides the old item immediately. Let the camera finish
    // recovering so the view isn't stranded at the last sampled angle.
    static void releaseItem() {
        track.releaseItem();
    }

    static void reset() {
        track.reset();
        owner = null;
        appliedPitch = appliedYaw = 0;
    }
}
