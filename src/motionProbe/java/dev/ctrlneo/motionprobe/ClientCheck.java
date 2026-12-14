package dev.ctrlneo.motionprobe;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ctrlneo.ctrlmotion.api.SocketBinding;
import dev.ctrlneo.ctrlmotion.api.client.MotionItemRenderer;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import dev.ctrlneo.roa.foundation.client.renderer.AimSockets;
import mod.azure.azurelib.common.animation.cache.AzBakedAnimationCache;
import mod.azure.azurelib.common.model.AzBakedModel;
import mod.azure.azurelib.common.model.cache.AzBakedModelCache;
import mod.azure.azurelib.common.render.item.AzItemRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Matrix4f;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/** Run after the initial loading overlay and again after a full resource reload. */
@EventBusSubscriber(modid = "motionprobe", value = Dist.CLIENT)
public final class ClientCheck {
    private static CompletableFuture<Void> reload;
    private static boolean finished;
    private static float pitch, yaw, roll;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeCamera(ViewportEvent.ComputeCameraAngles event) {
        pitch = event.getPitch();
        yaw = event.getYaw();
        roll = event.getRoll();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterCamera(ViewportEvent.ComputeCameraAngles event) {
        if (PeerRun.enabled())
            PeerClient.camera(event.getPitch() - pitch, event.getYaw() - yaw, event.getRoll() - roll);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeInput(PlayerTickEvent.Post event) {
        if (PeerRun.enabled() && event.getEntity() == Minecraft.getInstance().player && PeerClient.sprinting())
            event.getEntity().setSprinting(true);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (finished || !"client".equals(MotionProbe.MODE)) return;
        var mc = Minecraft.getInstance();
        if (!mc.isGameLoadFinished() || mc.getOverlay() != null) return;
        if (PeerRun.enabled()) {
            PeerClient.tick(mc);
            return;
        }
        if (reload != null && !reload.isDone()) return;
        if (reload != null) reload.join();
        verify("kettle", true);
        verify("rattler", false);
        if (reload == null) {
            reload = mc.reloadResourcePacks();
        } else {
            finished = true;
            MotionProbe.passed();
            mc.stop();
        }
    }

    private static void verify(String name, boolean sockets) {
        var item = BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow();
        Objects.requireNonNull(AzItemRendererRegistry.getOrNull(item), name + " renderer");
        var model = Objects.requireNonNull(AzBakedModelCache.getInstance()
                .getNullable(id("geo/item/weapons/" + name + ".geo.json")), name + " model");
        Objects.requireNonNull(model.getBoneOrNull("transform"), name + " root");
        if (sockets) {
            Objects.requireNonNull(model.getBoneOrNull("roa_aim"), name + " aim socket");
            Objects.requireNonNull(model.getBoneOrNull("roa_camera"), name + " camera track");
        }
        for (boolean left : new boolean[]{false, true})
            checkSockets(name, model, item.getDefaultInstance(), left, sockets);
        var animations = Objects.requireNonNull(AzBakedAnimationCache.getInstance()
                .getNullable(id("animations/item/weapons/" + name + ".animation.json")), name + " animations");
        for (String clip : new String[]{"weapon.idle", "weapon.aim", "weapon.fire", "weapon.aim_fire"})
            Objects.requireNonNull(animations.getAnimation(clip), name + " " + clip);
        if (sockets) {
            for (String clip : new String[]{"weapon.unholster", "weapon.sprinting", "weapon.reload"})
                Objects.requireNonNull(animations.getAnimation(clip), name + " " + clip);
        }
    }

    private static void checkSockets(String name, AzBakedModel model, ItemStack stack, boolean left, boolean hasPivot) {
        var rig = GunAzItemAnimator.defaultRig(name);
        var poses = new PoseStack();
        poses.translate(left ? -.56 : .56, -.52, -.72);
        var view = left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        Minecraft.getInstance().getItemRenderer().getModel(stack, null, null, 0)
                .getTransforms().getTransform(view).apply(left, poses);
        var original = new Matrix4f(poses.last().pose());
        poses.pushPose();
        boolean fitted = AimSockets.fit(poses, model, rig, stack, 1);
        var base = new Matrix4f(poses.last().pose());
        poses.popPose();
        if (fitted != hasPivot || (!hasPivot && !original.equals(base))) throw new AssertionError(name + " fallback");
        var parts = ServerCheck.attachments();
        stack.set(RoaDataComponents.GUN_ATTACHMENTS.get(), parts);
        if (!hasPivot) {
            if (AimSockets.fit(poses, model, rig, stack, 1) || !original.equals(poses.last().pose()))
                throw new AssertionError("Unresolved optic moved the authored pose");
            return;
        }

        var pivot = model.getBoneOrNull("roa_aim");
        poses.pushPose();
        MotionItemRenderer.centerSocket(poses, pivot, 1);
        if (!base.equals(poses.last().pose())) throw new AssertionError("Changed original Kettle framing");
        poses.popPose();
        stack.set(RoaDataComponents.AIM_SOCKET.get(), new SocketBinding("roa_aim"));
        poses.pushPose();
        if (!AimSockets.fit(poses, model, rig, stack, 1)) throw new AssertionError("No attachment fit");
        var equipped = new Matrix4f(poses.last().pose());
        poses.popPose();
        poses.pushPose();
        if (!MotionItemRenderer.fitSocket(poses, pivot, ServerCheck.OPTIC, 1)
                || !equipped.equals(poses.last().pose(), 1e-5f)) throw new AssertionError("Override lost priority");
        poses.popPose();

        parts.optic().set(RoaDataComponents.AIM_SOCKET.get(), new SocketBinding("missing"));
        poses.pushPose();
        AimSockets.fit(poses, model, rig, stack, 1);
        var fallback = new Matrix4f(poses.last().pose());
        poses.popPose();
        MotionItemRenderer.fitSocket(poses, pivot, new SocketBinding("roa_aim"), 1);
        if (!fallback.equals(poses.last().pose(), 1e-5f) || fallback.equals(equipped, 1e-5f))
            throw new AssertionError("Missing attachment did not restore the base socket");
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("roa", path);
    }
}
