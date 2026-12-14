package dev.ctrlneo.ctrlmotion.api;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Objects;

/** Immutable host-owned asset and bone names, safe to share across animator instances. */
public record RigDefinition(ResourceLocation id, ResourceLocation geometry, ResourceLocation texture,
                            ResourceLocation animations, String root, Map<String, String> sockets) {
    public RigDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(geometry, id + " requires geometry");
        Objects.requireNonNull(texture, id + " requires a texture");
        Objects.requireNonNull(animations, id + " requires animations");
        if (root == null || root.isBlank()) throw new IllegalArgumentException(id + " requires a root bone");
        sockets = Map.copyOf(sockets);
        for (var binding : sockets.entrySet()) {
            if (binding.getKey().isBlank() || binding.getValue().isBlank())
                throw new IllegalArgumentException(id + " has a blank socket binding");
        }
    }
}
