package dev.ctrlneo.ctrlmotion.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Consumer-owned playback lifetimes, confined to the caller's game thread.
 * Keys contain identities only, so the library never retains a world, entity or item stack.
 */
public final class PlaybackInstances<S> {
    public enum Hand { MAIN, OFF, NONE }

    public record Key(ResourceLocation rig, UUID holder, UUID item, Hand hand, ItemDisplayContext view) {
        public Key {
            Objects.requireNonNull(rig);
            Objects.requireNonNull(holder);
            Objects.requireNonNull(item);
            Objects.requireNonNull(hand);
            Objects.requireNonNull(view);
        }
    }

    @FunctionalInterface
    public interface Update<S> {
        void advance(S state, double elapsedTicks);
    }

    public static final class Instance<S> {
        private Key key;
        private final long id;
        private final S state;
        private long lastTick;
        private boolean started, released;

        private Instance(Key key, long id, S state) {
            this.key = key;
            this.id = id;
            this.state = Objects.requireNonNull(state);
        }

        public Key key() { return key; }
        /** A fresh event ID even when the same item is selected again. */
        public long id() { return id; }
        public S state() { return state; }
        public boolean released() { return released; }

        /** Use a monotonic logical tick. Repeated passes and stale updates never advance playback. */
        public boolean update(long tick, Update<S> update) {
            if (released || (started && tick <= lastTick)) return false;
            double elapsed = started ? (double) tick - lastTick : 1;
            lastTick = tick;
            started = true;
            update.advance(state, elapsed);
            return true;
        }
    }

    private final Map<Key, Instance<S>> live = new HashMap<>();
    private final BiConsumer<Key, S> onRelease;
    private long nextId;

    public PlaybackInstances(BiConsumer<Key, S> onRelease) {
        this.onRelease = Objects.requireNonNull(onRelease);
    }

    public Instance<S> acquire(Key key, Supplier<S> factory) {
        Objects.requireNonNull(key);
        return live.computeIfAbsent(key, k -> new Instance<>(k, ++nextId, factory.get()));
    }

    /** Read-only lookup. A draw call must never resurrect a released instance. */
    public Instance<S> find(Key key) {
        return live.get(key);
    }

    /** Replace a temporary client identity after the server supplies the persistent ID. */
    public void identify(Instance<S> instance, UUID item) {
        var key = instance.key;
        if (live.get(key) != instance) throw new IllegalArgumentException("Inactive playback instance");
        if (key.item().equals(item)) return;
        var replacement = new Key(key.rig(), key.holder(), item, key.hand(), key.view());
        if (live.putIfAbsent(replacement, instance) != null)
            throw new IllegalArgumentException("Playback already exists for " + replacement);
        live.remove(key);
        instance.key = replacement;
    }

    public void release(Instance<S> instance) {
        if (!live.remove(instance.key, instance)) return;
        instance.released = true;
        onRelease.accept(instance.key, instance.state);
    }

    public void releaseHolder(UUID holder) {
        for (var instance : java.util.List.copyOf(live.values()))
            if (instance.key.holder().equals(holder)) release(instance);
    }

    public void clear() {
        for (var instance : java.util.List.copyOf(live.values())) release(instance);
    }
}
