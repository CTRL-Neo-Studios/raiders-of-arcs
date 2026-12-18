package dev.ctrlneo.roa.foundation.client;

import com.mojang.logging.LogUtils;
import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.ctrlmotion.api.RigProfile.Layer;
import dev.ctrlneo.ctrlmotion.api.RigRegistry;
import dev.ctrlneo.ctrlmotion.api.client.RigResources;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.RoaItemRenderers;
import dev.ctrlneo.roa.foundation.utils.Reference;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class RoaRigProfiles {
    private static final RigRegistry REGISTRY = new RigRegistry();
    private static final Map<ResourceLocation, String> errors = new HashMap<>();
    private static final Set<String> ROLES = Set.of("idle", "sprint", "aim", "draw", "fire", "reload");
    public static final RigProfile.Transition DAMPED = new RigProfile.Transition(null, RigProfile.Curve.LINEAR);
    public static final RigProfile.Transition FADE = new RigProfile.Transition(null, RigProfile.Curve.SMOOTHSTEP);

    private RoaRigProfiles() {}

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        for (var entry : RoaItemRenderers.RENDERERS) {
            REGISTRY.register(defaults(definition(entry.mainItem.getId().getPath())));
        }
        var profiles = new RigResources(REGISTRY, RoaRigProfiles::validate,
                (id, ex) -> {
                    errors.put(id, ex.toString());
                    LogUtils.getLogger().error("Keeping previous rig {} after profile error", id, ex);
                });
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            errors.clear();
            AnimationDebug.reset();
            profiles.onResourceManagerReload(resources);
            // The baked loop clock can reset even if the profile itself was unchanged.
            var selected = GunAnimationStateManager.selected();
            if (selected != null) {
                selected.state().markers.suspend();
                selected.state().effects().clear();
            }
        });
    }

    static String error(ResourceLocation id) { return errors.get(id); }

    public static RigRegistry.Handle handle(String name) {
        return REGISTRY.require(Reference.of(name));
    }

    public static Map<String, RigProfile.Transition> transitions(ResourceLocation id) {
        return REGISTRY.find(id).map(handle -> handle.get().transitions()).orElse(Map.of());
    }

    public static boolean declaresSocket(ResourceLocation id, String socket) {
        return REGISTRY.find(id).map(handle -> handle.get().rig().sockets().containsKey(socket)).orElse(false);
    }

    public static void validate(RigProfile profile, Map<String, String> parents) {
        if (profile.layers().size() != ROLES.size()) throw new IllegalArgumentException("Expected layers " + ROLES);
        for (String role : ROLES) profile.layer(role);
        if (profile.layer("idle").optional()) throw new IllegalArgumentException("Idle must be required");
        if (profile.layer("fire").mask().isEmpty()) throw new IllegalArgumentException("Fire requires a detail mask");
        for (String name : profile.transitions().keySet()) {
            if (!Set.of("aim", "sprint", "action").contains(name))
                throw new IllegalArgumentException("Unknown transition " + profile.rig().id() + " transitions." + name);
        }
        if (!Set.of("left", "right").containsAll(profile.hands().keySet()))
            throw new IllegalArgumentException("Hand must be left or right");
        var rig = profile.rig();
        String pivot = rig.sockets().get("aim");
        if (pivot != null && !RigProfile.descends(parents, pivot, rig.root()))
            throw new IllegalArgumentException("Aim pivot must be under " + rig.root());
        var action = profile.transitions().get("action");
        if (action != null) {
            checkFade(profile, "action", action.seconds());
            if (action.enter() != null) checkFade(profile, "action.enter", action.enter().seconds());
            if (action.exit() != null) checkFade(profile, "action.exit", action.exit().seconds());
        }
    }

    private static void checkFade(RigProfile profile, String name, Double seconds) {
        if (seconds != null && seconds > .2)
            throw new IllegalArgumentException(profile.rig().id() + " transitions." + name + ".seconds exceeds 0.2 s");
    }

    public static RigDefinition definition(String name) {
        return new RigDefinition(Reference.of(name),
                Reference.of("geo/item/weapons/%s.geo.json", name),
                Reference.of("textures/item/weapons/%s.png", name),
                Reference.of("animations/item/weapons/%s.animation.json", name),
                "transform", Map.of("aim", "roa_aim", "camera", "roa_camera",
                        "leftHand", "roa_left_hand", "rightHand", "roa_right_hand"));
    }

    /** Legacy names stay available for projects that have not exported a profile yet. */
    public static RigProfile defaults(RigDefinition rig) {
        var hands = new HashMap<String, RigProfile.Hand>();
        for (String side : List.of("left", "right")) {
            String target = rig.sockets().get(side + "Hand");
            String upper = rig.sockets().get(side + "UpperArm");
            String forearm = rig.sockets().get(side + "Forearm");
            if (target == null || (upper == null) != (forearm == null)) continue;
            hands.put(side, upper == null
                    ? new RigProfile.Hand(target, side + "Arm", null, new Vec3(0, 2, 0), null, 1)
                    : new RigProfile.Hand(target, upper, forearm, new Vec3(0, -6, 0),
                            new Vec3(side.equals("left") ? -10 : 10, -4, 4), 1));
        }
        return new RigProfile(rig, List.of(
                new Layer("idle", "weapon.idle", List.of(), false),
                new Layer("sprint", "weapon.sprinting", List.of(), true),
                new Layer("aim", "weapon.aim", List.of(), true),
                new Layer("draw", "weapon.unholster", List.of(), true),
                new Layer("fire", "weapon.fire", List.of("trigger", "blowback_slider"), true),
                new Layer("reload", "weapon.reload", List.of(), true)), Map.of(), hands, null);
    }
}
