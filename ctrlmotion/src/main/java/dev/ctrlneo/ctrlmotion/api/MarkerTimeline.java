package dev.ctrlneo.ctrlmotion.api;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One forward-playback cursor per layer, owned by the playback instance (not the renderer). */
public final class MarkerTimeline {
    /** Ticks are local to the clip, after speed/seek. Change run on every retrigger.
     * A looping playhead wraps to zero. A non-looping one ignores backward clock corrections. */
    public record Playhead(String layer, String clip, long run, double tick, boolean looping, boolean visible) {
        public Playhead {
            if (layer.isBlank() || clip.isBlank() || !Double.isFinite(tick) || tick < 0)
                throw new IllegalArgumentException("Invalid marker playhead");
        }
    }

    public record Hit(String layer, long run, RigProfile.Marker marker) {}

    private Map<String, Playhead> previous = new HashMap<>();
    private Map<String, Playhead> current = new HashMap<>();
    private RigProfile profile;
    private boolean suspended;

    /** On resuming a hidden view, establish a baseline without replaying missed cues. */
    public void suspend() {
        previous.clear();
        current.clear();
        suspended = true;
    }

    /** Call once after evaluating all layers. Omit stopped layers, keep muted playheads advancing.
     * Order follows the supplied layers, then time, then declaration order for simultaneous markers. */
    public List<Hit> sample(RigProfile rig, List<Playhead> layers) {
        if (profile != null && profile != rig) suspend();
        profile = rig;
        var hits = new ArrayList<Hit>();
        current.clear();
        for (var head : layers) {
            if (current.put(head.layer(), head) != null)
                throw new IllegalArgumentException("Duplicate playhead " + head.layer());
            var last = previous.get(head.layer());
            if (suspended) continue;
            boolean same = last != null && last.clip().equals(head.clip()) && last.run() == head.run()
                    && last.looping() == head.looping();
            double from = same ? last.tick() : -1;
            if (from > head.tick()) {
                if (!head.looping()) {
                    current.put(head.layer(), last);
                    continue;
                }
                collect(head, from, Double.POSITIVE_INFINITY, hits);
                from = -1;
            }
            collect(head, from, head.tick(), hits);
        }
        var layersByRole = current;
        current = previous;
        previous = layersByRole;
        suspended = false;
        return List.copyOf(hits);
    }

    private void collect(Playhead head, double from, double through, List<Hit> hits) {
        if (!head.visible() || from == through) return;
        for (var marker : profile.markers()) {
            double tick = marker.time() * 20;
            if (marker.clip().equals(head.clip()) && tick > from && tick <= through)
                hits.add(new Hit(head.layer(), head.run(), marker));
        }
    }
}
