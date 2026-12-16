package dev.ctrlneo.roa.photon;

import com.google.gson.JsonObject;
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
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Each assets/<namespace>/weapon_fx/<path>.json belongs to the item <namespace>:<path>. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class EffectProfiles {
    private static final FileToIdConverter FILES = FileToIdConverter.json("weapon_fx");
    private static Map<ResourceLocation, List<Binding>> profiles = Map.of();

    enum Type { FLASH, SMOKE, CARTRIDGE, PARTICLE }
    enum Orientation { SOCKET, CAMERA, WORLD }

    record Binding(String name, String event, String layer, String socket, Type type, ResourceLocation fx,
                   Orientation orientation, Vec3 direction, float roll, int releaseDelay, int followTicks) {
        boolean matches(MarkerTimeline.Hit hit) {
            return event.equals(hit.marker().name()) && (layer == null || layer.equals(hit.layer()));
        }
    }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) EffectProfiles::reload);
        FirstPersonEffects.setStyleFactory(stack -> {
            var item = BuiltInRegistries.ITEM.getKey(stack.getItem());
            var bindings = profiles.get(item);
            return bindings == null ? null : new PhotonEffects(item, bindings);
        });
    }

    private static void reload(ResourceManager resources) {
        var next = new HashMap<ResourceLocation, List<Binding>>();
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
    }

    private static final Set<String> FIELDS = Set.of("event", "layer", "socket", "type", "fx", "orientation",
            "direction", "roll", "release_delay_ticks", "follow_ticks");

    static List<Binding> parse(JsonObject root) {
        if (!root.keySet().equals(Set.of("version", "effects")) || GsonHelper.getAsInt(root, "version") != 1)
            throw new IllegalArgumentException("Expected version 1 and effects");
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
                bindings.add(new Binding(name, required(data, "event"), data.has("layer") ? required(data, "layer") : null,
                        required(data, "socket"), type, ResourceLocation.parse(required(data, "fx")), orientation,
                        direction, (float) Math.toRadians(roll), delay, follow));
            } catch (RuntimeException bad) {
                throw new IllegalArgumentException("Invalid binding " + name, bad);
            }
        }
        return List.copyOf(bindings);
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
