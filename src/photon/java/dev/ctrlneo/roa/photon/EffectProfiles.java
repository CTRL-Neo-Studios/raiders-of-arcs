package dev.ctrlneo.roa.photon;

import com.google.gson.JsonObject;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.mojang.logging.LogUtils;
import dev.ctrlneo.ctrlmotion.api.MarkerTimeline;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Each assets/<namespace>/weapon_fx/<path>.json belongs to the item <namespace>:<path>. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class EffectProfiles {
    private static final FileToIdConverter FILES = FileToIdConverter.json("weapon_fx");
    // Omitted effects retain the default marker style. An explicit empty object silences it.
    record Profile(List<Binding> effects, ResourceLocation tracer, String tracerSocket, ResourceLocation impacts) {}
    private static Map<ResourceLocation, Profile> profiles = Map.of();

    enum Visibility { FIRST_PERSON, THIRD_PERSON }
    enum Type { FLASH, SMOKE, CARTRIDGE, PARTICLE }
    enum Orientation { SOCKET, CAMERA, WORLD }

    record Binding(String name, String event, String layer, String socket, Type type, ResourceLocation fx,
                   Orientation orientation, Vec3 direction, float roll, int releaseDelay, int followTicks,
                   Set<Visibility> visibility, int exposureColor) {
        boolean matches(MarkerTimeline.Hit hit) {
            return event.equals(hit.marker().name()) && (layer == null || layer.equals(hit.layer()));
        }
    }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) EffectProfiles::reload);
        WorldEffects.register();
        ProjectileTrails.register();
        FirstPersonEffects.setStyleFactory(stack -> {
            var item = BuiltInRegistries.ITEM.getKey(stack.getItem());
            var profile = profiles.get(item);
            return profile == null || profile.effects == null ? null
                    : new PhotonEffects(item, profile.effects, Visibility.FIRST_PERSON);
        });
    }

    static ResourceLocation tracer(ResourceLocation item) {
        var profile = item == null ? null : profiles.get(item);
        return profile == null ? null : profile.tracer;
    }

    static ResourceLocation impacts(ResourceLocation item) {
        var profile = profiles.get(item);
        return profile == null ? null : profile.impacts;
    }

    static String tracerSocket(ResourceLocation item) {
        return profiles.get(item).tracerSocket;
    }

    static List<Binding> worldBindings(ResourceLocation item) {
        return world.get(item);
    }

    private static Map<ResourceLocation, List<Binding>> world = Map.of();

    private static void reload(ResourceManager resources) {
        var next = new HashMap<ResourceLocation, Profile>();
        FILES.listMatchingResources(resources).forEach((file, resource) -> {
            var item = FILES.fileToId(file);
            try (var reader = resource.openAsReader()) {
                next.put(item, parse(GsonHelper.parse(reader)));
            } catch (IOException | RuntimeException bad) {
                if (profiles.containsKey(item)) next.put(item, profiles.get(item));
                LogUtils.getLogger().error("Invalid effect profile {}. Keeping previous bindings if available", file, bad);
            }
        });
        profiles = Map.copyOf(next);
        var visible = new HashMap<ResourceLocation, List<Binding>>();
        // Warm the definitions before the first short flash. Photon schedules GPU work on the render thread.
        var definitions = new HashSet<ResourceLocation>();
        profiles.forEach((item, profile) -> {
            var bindings = profile.effects;
            if (profile.tracer != null) definitions.add(profile.tracer);
            if (bindings == null) return;
            for (var binding : bindings) definitions.add(binding.fx);
            if (bindings.stream().anyMatch(b -> b.visibility.contains(Visibility.THIRD_PERSON))) visible.put(item, bindings);
        });
        ImpactProfiles.reload(resources, definitions);
        profiles.forEach((item, profile) -> {
            if (profile.impacts != null && !ImpactProfiles.contains(profile.impacts))
                LogUtils.getLogger().warn("Missing impact profile {} for {}. Skipping block effects", profile.impacts, item);
        });
        // Avoid submitting known missing files to Photon's asynchronous decoder. A failed
        // definition is isolated by its consumer, so other bindings still run.
        definitions.removeIf(id -> {
            var file = FXHelper.fileLocation(id);
            if (resources.getResource(file).isPresent()) return false;
            LogUtils.getLogger().warn("Missing Photon resource {}", file);
            return true;
        });
        ImpactEffects.clear();
        FXHelper.preload(definitions);
        world = Map.copyOf(visible);
        WorldEffects.clear();
        ProjectileTrails.clear();
    }

    private static final Set<String> FIELDS = Set.of("event", "layer", "socket", "type", "fx", "orientation",
            "direction", "roll", "release_delay_ticks", "follow_ticks", "visibility", "exposure_color");

    static Profile parse(JsonObject root) {
        if (!Set.of("version", "effects", "tracer", "tracer_socket", "impacts").containsAll(root.keySet())
                || GsonHelper.getAsInt(root, "version") != 1 || !(root.has("effects") || root.has("tracer") || root.has("impacts")))
            throw new IllegalArgumentException("Expected version 1 and effects, tracer or impacts");
        var impacts = root.has("impacts") ? ResourceLocation.parse(required(root, "impacts")) : null;
        var tracer = root.has("tracer") ? ResourceLocation.parse(required(root, "tracer")) : null;
        if (tracer == null && root.has("tracer_socket")) throw new IllegalArgumentException("tracer_socket requires tracer");
        String socket = root.has("tracer_socket") ? required(root, "tracer_socket") : "muzzle";
        if (!root.has("effects")) return new Profile(null, tracer, socket, impacts);
        var bindings = new ArrayList<Binding>();
        for (var entry : GsonHelper.getAsJsonObject(root, "effects").entrySet()) {
            String name = entry.getKey();
            try {
                if (!name.matches("[a-z0-9_.-]+")) throw new IllegalArgumentException("Invalid preview name");
                var data = entry.getValue().getAsJsonObject();
                for (var field : data.keySet()) {
                    if (!FIELDS.contains(field)) throw new IllegalArgumentException("Unknown field " + field);
                }
                var type = Type.valueOf(required(data, "type").toUpperCase(Locale.ROOT));
                var orientation = Orientation.valueOf(GsonHelper.getAsString(data, "orientation", "socket").toUpperCase(Locale.ROOT));
                var direction = new Vec3(0, 0, -1);
                if (data.has("direction")) {
                    var xyz = GsonHelper.getAsJsonArray(data, "direction");
                    if (xyz.size() != 3 || orientation != Orientation.SOCKET)
                        throw new IllegalArgumentException("direction needs three socket-local values");
                    direction = new Vec3(xyz.get(0).getAsDouble(), xyz.get(1).getAsDouble(), xyz.get(2).getAsDouble());
                    if (!direction.toVector3f().isFinite() || direction.lengthSqr() < 1e-8)
                        throw new IllegalArgumentException("Invalid direction");
                    direction = direction.normalize();
                }
                float roll = GsonHelper.getAsFloat(data, "roll", 0);
                if (!Float.isFinite(roll) || (data.has("roll") && orientation != Orientation.CAMERA))
                    throw new IllegalArgumentException("roll requires camera orientation");
                int delay = data.has("release_delay_ticks") ? ticks(data, "release_delay_ticks") : -1;
                int follow = data.has("follow_ticks") ? ticks(data, "follow_ticks") : 0;
                if (delay >= 0 && follow == 0) throw new IllegalArgumentException("Release delay requires follow_ticks");
                if ((type == Type.FLASH || type == Type.CARTRIDGE) && (orientation != Orientation.SOCKET || follow > 0))
                    throw new IllegalArgumentException("Flashes and cartridges require socket orientation and own their lifetime");
                String exposure = GsonHelper.getAsString(data, "exposure_color", "#281608");
                if (!exposure.matches("#[0-9a-fA-F]{6}") || (data.has("exposure_color") && type != Type.FLASH))
                    throw new IllegalArgumentException("exposure_color requires a flash and a #RRGGBB gain");
                var visibility = visibility(data);
                if (visibility.contains(Visibility.THIRD_PERSON) && (delay >= 0
                        || !"fire".equals(GsonHelper.getAsString(data, "layer", "fire"))))
                    throw new IllegalArgumentException("Third person supports fire markers without input-release conditions");
                bindings.add(new Binding(name, required(data, "event"), data.has("layer") ? required(data, "layer") : null,
                        required(data, "socket"), type, ResourceLocation.parse(required(data, "fx")), orientation,
                        direction, (float) Math.toRadians(roll), delay, follow, visibility, Integer.parseInt(exposure.substring(1), 16)));
            } catch (RuntimeException bad) {
                throw new IllegalArgumentException("Invalid binding " + name, bad);
            }
        }
        return new Profile(List.copyOf(bindings), tracer, socket, impacts);
    }

    private static Set<Visibility> visibility(JsonObject data) {
        if (!data.has("visibility")) return Set.of(Visibility.FIRST_PERSON);
        var result = EnumSet.noneOf(Visibility.class);
        for (var entry : GsonHelper.getAsJsonArray(data, "visibility")) {
            if (!result.add(Visibility.valueOf(entry.getAsString().toUpperCase(Locale.ROOT))))
                throw new IllegalArgumentException("Duplicate visibility");
        }
        if (result.isEmpty()) throw new IllegalArgumentException("Expected at least one view");
        return Set.copyOf(result);
    }

    private static String required(JsonObject data, String key) {
        String value = GsonHelper.getAsString(data, key);
        if (value.isBlank()) throw new IllegalArgumentException("Empty " + key);
        return value;
    }

    private static int ticks(JsonObject data, String key) {
        double value = GsonHelper.getAsDouble(data, key);
        if (!(value >= 0 && value <= Integer.MAX_VALUE && value == Math.rint(value)))
            throw new IllegalArgumentException("Invalid tick count for " + key);
        return (int) value;
    }
}
