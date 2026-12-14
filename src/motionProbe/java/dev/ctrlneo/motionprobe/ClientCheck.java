package dev.ctrlneo.motionprobe;

import mod.azure.azurelib.common.animation.cache.AzBakedAnimationCache;
import mod.azure.azurelib.common.model.cache.AzBakedModelCache;
import mod.azure.azurelib.common.render.item.AzItemRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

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
        var animations = Objects.requireNonNull(AzBakedAnimationCache.getInstance()
                .getNullable(id("animations/item/weapons/" + name + ".animation.json")), name + " animations");
        for (String clip : new String[]{"weapon.idle", "weapon.aim", "weapon.fire", "weapon.aim_fire"})
            Objects.requireNonNull(animations.getAnimation(clip), name + " " + clip);
        if (sockets) {
            for (String clip : new String[]{"weapon.unholster", "weapon.sprinting", "weapon.reload"})
                Objects.requireNonNull(animations.getAnimation(clip), name + " " + clip);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("roa", path);
    }
}
