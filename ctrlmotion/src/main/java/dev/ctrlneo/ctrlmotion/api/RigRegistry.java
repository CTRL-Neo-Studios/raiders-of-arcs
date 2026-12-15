package dev.ctrlneo.ctrlmotion.api;

import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/** Consumer-owned registrations. Register during setup and retain handles across resource reloads. */
public final class RigRegistry {
    private final Map<ResourceLocation, Handle> entries = new LinkedHashMap<>();

    public Handle register(RigProfile fallback) {
        var id = fallback.rig().id();
        var handle = new Handle(fallback);
        if (entries.putIfAbsent(id, handle) != null) throw new IllegalArgumentException("Duplicate rig " + id);
        return handle;
    }

    public Set<ResourceLocation> ids() {
        return Set.copyOf(entries.keySet());
    }

    public Optional<Handle> find(ResourceLocation id) {
        return Optional.ofNullable(entries.get(id));
    }

    public Handle require(ResourceLocation id) {
        var handle = entries.get(id);
        if (handle == null) throw new IllegalArgumentException("Unregistered rig " + id);
        return handle;
    }

    public static final class Handle implements Supplier<RigProfile> {
        private final RigProfile fallback;
        private volatile RigProfile active;

        private Handle(RigProfile fallback) {
            this.active = this.fallback = Objects.requireNonNull(fallback);
        }

        public ResourceLocation resource() {
            return fallback.rig().id().withPath(path -> "ctrlmotion/rigs/" + path + ".json");
        }

        @Override public RigProfile get() {
            return active;
        }

        public void reset() {
            active = fallback;
        }

        /** Publish only after validation. Preserve identity on unchanged reloads. */
        public void replace(RigProfile profile, Map<String, String> parents, Set<String> clips) {
            var id = fallback.rig().id();
            if (!id.equals(profile.rig().id())) throw new IllegalArgumentException("Expected rig " + id);
            profile.validate(parents, clips);
            if (!active.equals(profile)) active = profile;
        }
    }
}
