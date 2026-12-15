package dev.ctrlneo.ctrlmotion.api.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.ctrlmotion.api.RigProfileJson;
import dev.ctrlneo.ctrlmotion.api.RigRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/** Opt-in listener. Read from the winning pack, independently of AzureLib's bake order. */
public record RigResources(RigRegistry registry, BiConsumer<RigProfile, Map<String, String>> validateHost,
                           BiConsumer<ResourceLocation, Exception> onError) implements ResourceManagerReloadListener {
    @Override
    public void onResourceManagerReload(ResourceManager resources) {
        for (var id : registry.ids()) {
            var handle = registry.require(id);
            try {
                var resource = resources.getResource(handle.resource());
                if (resource.isEmpty()) {
                    handle.reset();
                    continue;
                }
                RigProfile profile;
                try (var reader = resource.get().openAsReader()) {
                    profile = RigProfileJson.read(id, reader);
                }
                var rig = profile.rig();
                resources.getResourceOrThrow(rig.texture());
                var parents = parents(read(resources, rig.geometry()));
                var clips = read(resources, rig.animations()).getAsJsonObject("animations");
                for (var marker : profile.markers()) {
                    if (!clips.has(marker.clip())) throw new IllegalArgumentException("Missing marker clip " + marker.clip());
                    var clip = clips.getAsJsonObject(marker.clip());
                    if (clip.has("animation_length") && !(marker.time() <= clip.get("animation_length").getAsDouble()))
                        throw new IllegalArgumentException("Marker past end of clip " + marker);
                }
                validateHost.accept(profile, parents);
                handle.replace(profile, parents, clips.keySet());
            } catch (IOException | RuntimeException ex) {
                onError.accept(id, ex);
            }
        }
    }

    private static JsonObject read(ResourceManager manager, ResourceLocation location) throws IOException {
        try (var reader = manager.openAsReader(location)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    public static Map<String, String> parents(JsonObject geometry) {
        var bones = geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
        var parents = new HashMap<String, String>();
        for (var value : bones) {
            var bone = value.getAsJsonObject();
            String name = bone.get("name").getAsString();
            if (parents.put(name, bone.has("parent") ? bone.get("parent").getAsString() : "") != null)
                throw new IllegalArgumentException("Duplicate bone " + name);
        }
        return Map.copyOf(parents);
    }
}
