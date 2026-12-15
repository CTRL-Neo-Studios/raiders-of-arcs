package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.mojang.logging.LogUtils;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.RoaItems;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/** Development only. Snapshot one world-space puff from the local first-person hand pass. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class RattlerPhoton {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("roa", "rattler/muzzle_burst_smoke");
    private static boolean enabled = true;
    private static int played;
    private static int failedGeneration = -1;

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        FirstPersonEffects.setSmokeOverride(RattlerPhoton::smoke);
        event.getDispatcher().register(Commands.literal("rattlerfx")
                .executes(ctx -> status())
                .then(Commands.literal("on").executes(ctx -> { enabled = true; return status(); }))
                .then(Commands.literal("off").executes(ctx -> { enabled = false; return status(); }))
                .then(Commands.literal("preview").executes(ctx -> preview())));
    }

    private static int status() {
        boolean active = enabled && failedGeneration != FXHelper.generation();
        message("Rattler smoke • " + (active ? "Photon" : "vanilla") + " • Photon bursts " + played);
        return 1;
    }

    private static void message(String text) {
        Minecraft.getInstance().gui.getChat().addMessage(Component.literal(text));
    }

    private static int preview() {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null) return 0;
        var stack = player.getMainHandItem();
        var view = player.getMainArm() == HumanoidArm.RIGHT
                ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        var main = GunAnimationStateManager.mainView(stack, view);
        var frame = GunAnimationStateManager.frame();
        if (main == null || !stack.is(RoaItems.RATTLER.get()) || frame == null || !frame.sockets().containsKey("muzzle")) {
            message("Hold Rattler in first person with the HUD visible and a muzzle socket.");
            return 0;
        }
        if (!RoaConfig.CLIENT.firstPersonSmoke.get() || mc.options.particles().get() == ParticleStatus.MINIMAL) {
            message("Enable first-person smoke and set particles above Minimal.");
            return 0;
        }
        main.state().effects().previewSmoke("muzzle");
        return 1;
    }

    private static boolean smoke(ItemStack stack, Vec3 position) {
        if (!enabled || !stack.is(RoaItems.RATTLER.get()) || failedGeneration == FXHelper.generation()) return false;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.options.particles().get() == ParticleStatus.MINIMAL) return false;
        try {
            var fx = FXHelper.getFX(ID);
            if (fx == null || fx.getFxData().objects().size() != 1
                    || !(fx.getFxData().objects().getFirst() instanceof ParticleEmitter emitter)
                    || emitter.config.isLooping() || !fx.getFxData().timeline().isEmpty()
                    || emitter.config.physics.isEnable() || emitter.config.trails.isEnable()
                    || emitter.config.subEmitters.isEnable()) {
                throw new IllegalStateException("Expected one non-looping smoke emitter without physics, trails, sub-emitters or timeline in " + ID);
            }
            new SocketBurst(emitter.config, position).play(level);
            played++;
            LogUtils.getLogger().debug("Rattler Photon burst {} at {}", played, position);
            return true;
        } catch (RuntimeException failure) {
            failedGeneration = FXHelper.generation();
            LogUtils.getLogger().warn("Photon smoke failed. Using vanilla until FX cache reload", failure);
            return false;
        }
    }
}
