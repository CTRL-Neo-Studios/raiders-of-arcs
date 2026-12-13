package dev.ctrlneo.roa.foundation.client;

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
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A root animation bone drives the local view without changing player rotation. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class ItemCameraMotion {
    // Camera setup precedes the item render. Consume the last rendered pose once,
    // so a hidden hand or a context change cannot leave the camera tilted.
    private static final Vector3f pending = new Vector3f();
    private static final Vector3f current = new Vector3f();
    private static ItemStack source;

    public static void capture(ItemStack stack, ItemDisplayContext display, AzBone bone) {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.getMainHandItem().is(stack.getItem())) return;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        if (right != (display == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)) return;

        source = player.getMainHandItem();
        pending.set(bone.getRotX(), bone.getRotY(), bone.getRotZ());
    }

    @SubscribeEvent
    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        current.zero();
        if (source != null && mc.player != null && source == mc.player.getMainHandItem()
                && event.getCamera().getEntity() == mc.player && mc.options.getCameraType().isFirstPerson()
                && !mc.options.hideGui && !mc.player.isSpectator() && !mc.player.isSleeping()) {
            current.set(pending).mul(RoaConfig.CLIENT.cameraMotion.get().floatValue());
        }
        source = null;
        if (current.lengthSquared() == 0) return;

        // NeoForge's camera uses negative YXZ angles in degrees.
        event.setPitch(event.getPitch() - (float) Math.toDegrees(current.x));
        event.setYaw(event.getYaw() - (float) Math.toDegrees(current.y));
        event.setRoll(event.getRoll() - (float) Math.toDegrees(current.z));
    }

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        // Minecraft cancels the world view matrix for the hand pass. Reapply
        // only the animated view rotation once on the shared hand pose stack.
        if (event.getHand() == InteractionHand.MAIN_HAND && current.lengthSquared() != 0) {
            event.getPoseStack().mulPose(new Quaternionf().rotationYXZ(current.y, current.x, current.z).conjugate());
        }
    }
}
