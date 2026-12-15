package dev.ctrlneo.ctrlmotion.api;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Host-owned, synchronous output for newly sampled frames. No global registrations. */
public final class MarkerBus<K, P> {
    public record Event<K, P>(K source, MotionFrame<P> frame, MarkerTimeline.Hit hit) {
        public RigProfile.Marker marker() { return hit.marker(); }

        public Optional<SocketTransform> socket() {
            return Optional.ofNullable(marker().socket()).map(frame.sockets()::get);
        }
    }

    public interface Subscription extends AutoCloseable {
        @Override void close();
    }

    private final CopyOnWriteArrayList<Consumer<Event<K, P>>> listeners = new CopyOnWriteArrayList<>();

    public Subscription subscribe(Consumer<Event<K, P>> listener) {
        Objects.requireNonNull(listener);
        Consumer<Event<K, P>> registration = listener::accept;
        listeners.add(registration);
        return () -> listeners.remove(registration);
    }

    /** Publish once when the host commits a frame, never on individual render passes. */
    public void publish(K source, MotionFrame<P> frame) {
        if (listeners.isEmpty()) return;
        for (var hit : frame.markers()) {
            var event = new Event<>(source, frame, hit);
            for (var listener : listeners) listener.accept(event);
        }
    }
}
