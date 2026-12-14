package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.client.CameraTrack;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.RoaConfig;
import mod.azure.azurelib.common.model.AzBone;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** A root animation bone drives the local view without changing player rotation. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class ItemCameraMotion {
    private static final CameraTrack<ItemStack> track = new CameraTrack<>();

    public static void capture(ItemStack stack, ItemDisplayContext display, AzBone bone) {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.getMainHandItem().is(stack.getItem())) return;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        if (right != (display == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)) return;

        track.capture(player.getMainHandItem(), bone);
    }

    @SubscribeEvent
    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        boolean active = mc.player != null
                && event.getCamera().getEntity() == mc.player && mc.options.getCameraType().isFirstPerson()
                && !mc.options.hideGui && !mc.player.isSpectator() && !mc.player.isSleeping();
        track.consume(active ? mc.player.getMainHandItem() : null, RoaConfig.CLIENT.cameraMotion.get().floatValue());
        event.setPitch(event.getPitch() + track.pitchDegrees());
        event.setYaw(event.getYaw() + track.yawDegrees());
        event.setRoll(event.getRoll() + track.rollDegrees());
    }

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        if (event.getHand() == InteractionHand.MAIN_HAND) track.applyToHand(event.getPoseStack());
    }
}
