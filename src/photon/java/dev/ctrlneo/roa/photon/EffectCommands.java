package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FXHelper;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import java.util.List;

@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class EffectCommands {
    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        var root = Commands.literal("weaponfx")
                .executes(ctx -> status())
                .then(Commands.literal("trail").executes(ctx -> previewTrail()))
                .then(Commands.literal("impact").executes(ctx -> message(ImpactEffects.preview())))
                .then(Commands.literal("on").executes(ctx -> toggle(true)))
                .then(Commands.literal("off").executes(ctx -> toggle(false)))
                .then(Commands.literal("preview").then(Commands.argument("binding", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(names(), builder))
                        .executes(ctx -> preview(StringArgumentType.getString(ctx, "binding")))));
        event.getDispatcher().register(root);
        // Compatibility shortcuts for the original preview controls.
        event.getDispatcher().register(Commands.literal("rattlerfx")
                .executes(ctx -> status())
                .then(Commands.literal("on").executes(ctx -> toggle(true)))
                .then(Commands.literal("off").executes(ctx -> toggle(false)))
                .then(Commands.literal("preview").executes(ctx -> preview("burst")))
                .then(Commands.literal("residual").executes(ctx -> preview("residual")))
                .then(Commands.literal("flash").executes(ctx -> preview("flash")))
                .then(Commands.literal("cartridge").executes(ctx -> preview("cartridge"))));
    }

    private static FirstPersonEffects current() {
        var player = Minecraft.getInstance().player;
        if (player == null) return null;
        var view = player.getMainArm() == HumanoidArm.RIGHT
                ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        var main = GunAnimationStateManager.mainView(player.getMainHandItem(), view);
        return main == null ? null : main.state().effects();
    }

    private static List<String> names() {
        var effects = current();
        if (effects == null || !(effects.style() instanceof PhotonEffects style)) return List.of();
        return style.tracks.stream().map(t -> t.binding.name()).toList();
    }

    private static int toggle(boolean enabled) {
        RoaConfig.CLIENT.photonEffects.set(enabled);
        RoaConfig.CLIENT.photonEffects.save();
        if (!enabled) {
            WorldEffects.clear();
            ProjectileTrails.clear();
            ImpactEffects.clear();
        }
        return status();
    }

    private static ResourceLocation heldTrail() {
        var player = Minecraft.getInstance().player;
        return player == null ? null : EffectProfiles.tracer(BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()));
    }

    private static int previewTrail() {
        var id = heldTrail();
        if (id == null) return message("Hold an item with a tracer profile.");
        if (!ProjectileTrails.preview(id)) return message("Trail unavailable. Check /weaponfx on, particle quality and the log.");
        return 1;
    }

    private static int status() {
        var impact = ImpactEffects.heldProfile();
        if (impact != null) message("Impacts → " + impact + " • /weaponfx impact");
        var trail = heldTrail();
        if (trail != null) message("Projectile → " + trail + " • /weaponfx trail");
        var effects = current();
        if (effects == null || !(effects.style() instanceof PhotonEffects style))
            return trail != null || impact != null ? 1 : message("No profile active. Hold a configured item in first person with the HUD visible.");
        message(style.item + " • " + (PhotonEffects.enabled() ? "Photon" : "default"));
        for (var track : style.tracks) {
            var b = track.binding;
            message(b.name() + " • " + (b.layer() == null ? "*" : b.layer()) + "/" + b.event()
                    + " → " + b.socket() + " • " + b.fx()
                    + (track.failed == FXHelper.generation() ? " (failed, see log)" : ""));
        }
        return 1;
    }

    private static int message(String text) {
        Minecraft.getInstance().gui.getChat().addMessage(Component.literal(text));
        return 0;
    }

    private static int preview(String name) {
        var effects = current();
        if (effects == null || !(effects.style() instanceof PhotonEffects style)) return status();
        for (var track : style.tracks) {
            if (!track.binding.name().equals(name)) continue;
            if (!track.allowed()) return message("Check the client effect settings and particle quality.");
            if (!PhotonEffects.enabled()) {
                if (track.binding.type() != EffectProfiles.Type.SMOKE || track.binding.followTicks() > 0)
                    return message("Enable Photon using /weaponfx on.");
                effects.previewSmoke(track.binding.socket());
            } else if (track.failed == FXHelper.generation()) {
                return message("Binding unavailable. Check the log and reload resources.");
            } else track.preview = true;
            return 1;
        }
        return message("Unknown effect. Choose from " + String.join(", ", names()));
    }
}
