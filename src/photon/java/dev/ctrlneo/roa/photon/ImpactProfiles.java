package dev.ctrlneo.roa.photon;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolve tags at hit time, after the server has synchronized its block tags. */
final class ImpactProfiles {
    private static final FileToIdConverter FILES = FileToIdConverter.json("impact_profiles");
    private static Map<ResourceLocation, Table> tables = Map.of();

    record Decal(ResourceLocation texture, ResourceLocation glow, float size, int lifetime, int fade,
                 int cooling, int hot, int ember) {}
    record Surface(String name, List<ResourceLocation> effects, Decal decal) {}
    private record Rule(List<ResourceLocation> blocks, List<TagKey<Block>> tags, Surface surface) {}
    private record Table(List<Rule> rules, Surface fallback) {}

    static boolean contains(ResourceLocation id) { return tables.containsKey(id); }

    static Surface resolve(ResourceLocation id, BlockState state) {
        var table = tables.get(id);
        if (table == null) return null;
        var block = state.getBlockHolder().unwrapKey().orElseThrow().location();
        for (var rule : table.rules)
            if (rule.blocks.contains(block) || rule.tags.stream().anyMatch(state::is)) return rule.surface;
        return table.fallback;
    }

    static void reload(ResourceManager resources, Set<ResourceLocation> preload) {
        var next = new HashMap<ResourceLocation, Table>();
        FILES.listMatchingResources(resources).forEach((file, resource) -> {
            var id = FILES.fileToId(file);
            try (var reader = resource.openAsReader()) {
                next.put(id, parse(GsonHelper.parse(reader), resources));
            } catch (IOException | RuntimeException bad) {
                if (tables.containsKey(id)) next.put(id, tables.get(id));
                LogUtils.getLogger().error("Invalid impact profile {}. Keeping previous definition if available", file, bad);
            }
        });
        tables = Map.copyOf(next);
        for (var table : tables.values()) {
            preload.addAll(table.fallback.effects);
            for (var rule : table.rules) preload.addAll(rule.surface.effects);
        }
    }

    static Table parse(JsonObject root, ResourceManager resources) {
        if (GsonHelper.getAsInt(root, "version") != 1 || !Set.of("version", "decals", "materials").containsAll(root.keySet()))
            throw new IllegalArgumentException("Expected impact profile version 1");
        var decals = new HashMap<String, Decal>();
        GsonHelper.getAsJsonObject(root, "decals", new JsonObject()).entrySet().forEach(entry -> {
            var data = entry.getValue().getAsJsonObject();
            if (!Set.of("texture", "glow", "size", "lifetime_ticks", "fade_ticks", "cool_ticks", "hot", "ember").containsAll(data.keySet()))
                throw new IllegalArgumentException("Unknown decal field on " + entry.getKey());
            int life = ticks(data, "lifetime_ticks", 200, 1, 2400);
            float size = GsonHelper.getAsFloat(data, "size", .25f);
            if (!(size > 0 && size <= 1)) throw new IllegalArgumentException("Decal size must be in (0,1]");
            var glow = data.has("glow") ? ResourceLocation.parse(GsonHelper.getAsString(data, "glow")) : null;
            var texture = ResourceLocation.parse(GsonHelper.getAsString(data, "texture"));
            if (glow != null && resources.getResource(glow).isEmpty()) {
                LogUtils.getLogger().warn("Missing impact glow {} on {}. Keeping the unlit mark", glow, entry.getKey());
                glow = null;
            }
            if (resources.getResource(texture).isEmpty()) {
                LogUtils.getLogger().warn("Missing decal texture {} on {}. Keeping material particles", texture, entry.getKey());
                decals.put(entry.getKey(), null);
                return;
            }
            decals.put(entry.getKey(), new Decal(texture,
                    glow, size, life, ticks(data, "fade_ticks", Math.min(30, life), 0, life),
                    ticks(data, "cool_ticks", Math.min(9, life), 0, life),
                    color(data, "hot", "#fff19b"), color(data, "ember", "#ff4806")));
        });
        var rules = new ArrayList<Rule>();
        Surface fallback = null;
        for (var entry : GsonHelper.getAsJsonObject(root, "materials").entrySet()) {
            String name = entry.getKey();
            var data = entry.getValue().getAsJsonObject();
            if (!Set.of("match", "fx", "decal").containsAll(data.keySet()))
                throw new IllegalArgumentException("Unknown material field on " + name);
            var effects = new ArrayList<ResourceLocation>();
            if (data.has("fx")) for (var effect : GsonHelper.getAsJsonArray(data, "fx"))
                effects.add(ResourceLocation.parse(effect.getAsString()));
            if (effects.size() > 4) throw new IllegalArgumentException("At most four effects per material");
            String decalName = GsonHelper.getAsString(data, "decal", null);
            if (decalName != null && !decals.containsKey(decalName))
                throw new IllegalArgumentException("Unknown decal " + decalName + " on " + name);
            var decal = decals.get(decalName);
            var surface = new Surface(name, List.copyOf(effects), decal);
            if ("default".equals(name)) {
                if (data.has("match")) throw new IllegalArgumentException("default must not have match");
                fallback = surface;
                continue;
            }
            var blocks = new ArrayList<ResourceLocation>();
            var tags = new ArrayList<TagKey<Block>>();
            for (var selector : GsonHelper.getAsJsonArray(data, "match")) {
                String token = selector.getAsString();
                if (token.startsWith("#")) tags.add(TagKey.create(Registries.BLOCK, ResourceLocation.parse(token.substring(1))));
                else blocks.add(ResourceLocation.parse(token));
            }
            if (blocks.isEmpty() && tags.isEmpty()) throw new IllegalArgumentException("Empty match for " + name);
            rules.add(new Rule(blocks, tags, surface));
        }
        if (fallback == null) throw new IllegalArgumentException("Missing default material");
        return new Table(List.copyOf(rules), fallback);
    }

    private static int ticks(JsonObject data, String key, int fallback, int min, int max) {
        double n = GsonHelper.getAsDouble(data, key, fallback);
        if (!(n >= min && n <= max && n == Math.rint(n))) throw new IllegalArgumentException("Invalid " + key);
        return (int) n;
    }

    private static int color(JsonObject data, String key, String fallback) {
        String color = GsonHelper.getAsString(data, key, fallback);
        if (!color.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Expected #RRGGBB for " + key);
        return Integer.parseInt(color.substring(1), 16);
    }
}
