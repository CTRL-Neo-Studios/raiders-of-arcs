package dev.ctrlneo.ctrlmotion.api;

import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Immutable profile. Role names and gameplay semantics belong to the consumer. */
public record RigProfile(RigDefinition rig, List<Layer> layers, Map<String, Transition> transitions,
                         Map<String, Hand> hands, SocketBinding aimSocket, List<Marker> markers) {
    public RigProfile(RigDefinition rig, List<Layer> layers, Map<String, Transition> transitions,
                      Map<String, Hand> hands, SocketBinding aimSocket) {
        this(rig, layers, transitions, hands, aimSocket, List.of());
    }

    public RigProfile {
        Objects.requireNonNull(rig);
        layers = List.copyOf(layers);
        transitions = Map.copyOf(transitions);
        hands = Map.copyOf(hands);
        markers = markers.stream().sorted(java.util.Comparator.comparingDouble(Marker::time)).toList();
        var unique = new HashSet<Marker>();
        for (var marker : markers) {
            if (!unique.add(marker)) throw new IllegalArgumentException(rig.id() + " duplicate marker " + marker);
            if (marker.socket() != null && !rig.sockets().containsKey(marker.socket()))
                throw new IllegalArgumentException(rig.id() + " unknown marker socket " + marker.socket());
        }
        var roles = new HashSet<String>();
        for (var layer : layers) {
            if (!roles.add(layer.role())) throw new IllegalArgumentException(rig.id() + " duplicate layer " + layer.role());
        }
        if (roles.isEmpty()) throw new IllegalArgumentException(rig.id() + " needs at least one layer");
        if (aimSocket != null && !aimSocket.isValid()) throw new IllegalArgumentException(rig.id() + " invalid aim_socket");
    }

    /** Clip-local seconds, independent of layer speed. A null socket is an unbound cue. */
    public record Marker(String clip, double time, String name, String socket) {
        public Marker {
            if (clip.isBlank() || name.isBlank() || time < 0 || !Double.isFinite(time * 20))
                throw new IllegalArgumentException("Invalid marker " + name + " on " + clip);
            if (time == 0) time = 0; // Normalize negative zero for duplicate detection.
        }
    }

    public record Layer(String role, String clip, List<String> mask, boolean optional) {
        public Layer {
            mask = List.copyOf(mask);
            if (role.isBlank() || clip.isBlank() || mask.stream().anyMatch(String::isBlank))
                throw new IllegalArgumentException("Blank layer role, clip or mask");
        }
    }

    public enum Curve {
        LINEAR, SMOOTHSTEP;

        public double apply(double progress) {
            double t = Math.clamp(progress, 0, 1);
            return this == LINEAR ? t : t * t * (3 - 2 * t);
        }
    }

    private static void validateSeconds(Double seconds) {
        if (seconds != null && (!Double.isFinite(seconds) || seconds < 0 || seconds > 60))
            throw new IllegalArgumentException("Transition seconds must be within 0..60");
    }

    /** Null fields inherit independently from the shared role, then the host. */
    public record TransitionOverride(Double seconds, Curve curve) {
        public TransitionOverride {
            validateSeconds(seconds);
            if (seconds == null && curve == null) throw new IllegalArgumentException("Expected seconds or curve");
        }
    }

    public enum Source { DIRECTION, ROLE, HOST }

    public record ResolvedTransition(double seconds, Curve curve, Source secondsSource, Source curveSource) {}

    public record Transition(Double seconds, Curve curve, TransitionOverride enter, TransitionOverride exit) {
        public static final Transition INHERIT = new Transition(null, null, null, null);

        public Transition(Double seconds, Curve curve) {
            this(seconds, Objects.requireNonNull(curve), null, null);
        }

        public Transition { validateSeconds(seconds); }

        public ResolvedTransition resolve(boolean entering, double fallbackSeconds, Curve fallbackCurve) {
            var side = entering ? enter : exit;
            boolean hasTime = side != null && side.seconds != null;
            boolean hasCurve = side != null && side.curve != null;
            return new ResolvedTransition(hasTime ? side.seconds : duration(fallbackSeconds),
                    hasCurve ? side.curve : curve != null ? curve : fallbackCurve,
                    hasTime ? Source.DIRECTION : seconds != null ? Source.ROLE : Source.HOST,
                    hasCurve ? Source.DIRECTION : curve != null ? Source.ROLE : Source.HOST);
        }

        public double duration(double fallback) {
            return seconds == null ? fallback : seconds;
        }

        public double apply(double progress) {
            return Objects.requireNonNullElse(curve, Curve.LINEAR).apply(progress);
        }
    }

    /** arm is either the rigid bone or the upper segment. Wrist is local, pole is in model space. */
    public record Hand(String target, String arm, String forearm, Vec3 wrist, Vec3 pole, double strength) {
        public Hand {
            if (target.isBlank() || arm.isBlank() || target.equals(arm) || !finite(wrist)
                    || !Double.isFinite(strength) || strength < 0 || strength > 1)
                throw new IllegalArgumentException("Invalid hand binding, wrist or strength");
            if (forearm != null && (forearm.isBlank() || forearm.equals(arm) || forearm.equals(target)
                    || wrist.lengthSqr() == 0 || !finite(pole)))
                throw new IllegalArgumentException("Two-bone fitting requires distinct segments, a wrist and a pole");
        }

        private static boolean finite(Vec3 value) {
            return value != null && value.toVector3f().isFinite();
        }
    }

    public Layer layer(String role) {
        for (var layer : layers) if (layer.role().equals(role)) return layer;
        throw new IllegalArgumentException(rig.id() + " missing layer " + role);
    }

    /** Validate declared bindings against the model and clip file before publishing the profile. */
    public void validate(Map<String, String> parents, Set<String> clips) {
        require(parents.containsKey(rig.root()), "missing root " + rig.root());
        for (var layer : layers) {
            require(layer.optional() || clips.contains(layer.clip()), "missing clip " + layer.clip());
            for (var bone : layer.mask()) require(parents.containsKey(bone), "missing mask bone " + bone);
        }
        for (var marker : markers) require(clips.contains(marker.clip()), "missing marker clip " + marker.clip());
        for (var name : rig.sockets().values()) require(parents.containsKey(name), "missing socket " + name);
        if (aimSocket != null) require(descends(parents, aimSocket.bone(), rig.root()), "invalid aim_socket bone");
        for (var hand : hands.values()) {
            require(descends(parents, hand.arm(), rig.root()), "invalid arm " + hand.arm());
            require(descends(parents, hand.target(), rig.root()) && !descends(parents, hand.target(), hand.arm()),
                    "missing or dependent target " + hand.target());
            if (hand.forearm() != null)
                require(descends(parents, hand.forearm(), hand.arm()), "invalid forearm " + hand.forearm());
        }
    }

    public static boolean descends(Map<String, String> parents, String bone, String root) {
        for (int i = 0; i < parents.size() && bone != null && parents.containsKey(bone); i++) {
            if (bone.equals(root)) return true;
            bone = parents.get(bone);
        }
        return false;
    }

    private void require(boolean valid, String error) {
        if (!valid) throw new IllegalArgumentException(rig.id() + " " + error);
    }
}
