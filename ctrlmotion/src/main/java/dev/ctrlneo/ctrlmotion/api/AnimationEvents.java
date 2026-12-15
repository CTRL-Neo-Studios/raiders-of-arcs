package dev.ctrlneo.ctrlmotion.api;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.function.Consumer;

/**
 * A single playback instance's one-shots. The host chooses the channel and payload types.
 * Sequence numbers increase independently per channel. Time is in fractional local ticks.
 */
public final class AnimationEvents<K, V> {
    public record Event<K, V>(K channel, long sequence, double tick, V payload) {
        public Event {
            Objects.requireNonNull(channel);
            if (!Double.isFinite(tick)) throw new IllegalArgumentException("Invalid event time");
        }

        public double age(double now) { return now - tick; }
    }

    private record Pending<K, V>(Event<K, V> event, long order) {}
    private final PriorityQueue<Pending<K, V>> pending = new PriorityQueue<>(
            Comparator.<Pending<K, V>>comparingDouble(p -> p.event.tick()).thenComparingLong(Pending::order));
    private final Map<K, Long> accepted = new HashMap<>();
    private final Map<K, Event<K, V>> latest = new HashMap<>();
    private long order;

    /** Returns false for duplicate or stale submissions, including before the first sample. */
    public boolean submit(K channel, long sequence, double tick, V payload) {
        var event = new Event<>(channel, sequence, tick, payload);
        Long previous = accepted.get(channel);
        if (previous != null && sequence <= previous) return false;
        accepted.put(channel, sequence);
        pending.add(new Pending<>(event, order++));
        return true;
    }

    /** Deliver all due events in time order, preserving submission order at equal times. */
    public void dispatch(double now, Consumer<Event<K, V>> handler) {
        if (!Double.isFinite(now)) throw new IllegalArgumentException("Invalid sample time");
        while (!pending.isEmpty() && pending.peek().event.tick() <= now) {
            var event = pending.remove().event;
            var previous = latest.get(event.channel());
            if (previous != null && previous.sequence() >= event.sequence()) continue;
            latest.put(event.channel(), event);
            handler.accept(event);
        }
    }

    /** A replacement animator can resume a live clip without replaying its side effects. */
    public Event<K, V> latest(K channel) { return latest.get(channel); }

    public void clear() {
        pending.clear();
        latest.clear();
        accepted.clear();
    }
}
