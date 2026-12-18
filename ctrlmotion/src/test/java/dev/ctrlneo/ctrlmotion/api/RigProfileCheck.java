package dev.ctrlneo.ctrlmotion.api;

import net.minecraft.resources.ResourceLocation;

import java.io.StringReader;
import java.util.Map;
import java.util.List;
import java.util.Set;

/** Exercise the registration contract without a client, the game registry or a host mod. */
public final class RigProfileCheck {
    private static final ResourceLocation ID = ResourceLocation.parse("example:tools/scanner");
    private static final String JSON = """
            {
              "version":1, "geometry":"example:geo/scanner.geo.json", "texture":"example:textures/scanner.png",
              "animations":"example:animations/scanner.animation.json", "root":"base",
              "layers":[{"role":"rest","clip":"ready"},{"role":"scan","clip":"pulse","optional":true,"mask":["screen"]}],
              "sockets":{"display":"screen"}, "aim_socket":{"bone":"screen","eye_offset":[0,1,0]},
              "transitions":{"scan":{"seconds":0.4,"curve":"smoothstep"}},
              "hands":{"grip":{"target":"handle","arm":"upper","forearm":"lower","wrist":[0,-6,0],
                               "pole":[-10,-4,4],"strength":0.75}}
            }
            """;
    private static final Map<String, String> PARENTS = Map.of("base", "", "screen", "base", "handle", "base",
            "upper", "base", "lower", "upper");

    private static RigProfile parse(String json) {
        return RigProfileJson.read(ID, new StringReader(json));
    }

    private static void reject(Runnable test) {
        try {
            test.run();
            throw new AssertionError("Invalid rig accepted");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains(ID.toString())) throw new AssertionError("Missing rig id", expected);
        }
    }

    private static void checkTransitions() {
        String base = JSON.replace("\"seconds\":0.4,\"curve\":\"smoothstep\"", "%s");
        var rule = parse(base.formatted("""
                "seconds":0.4,"curve":"smoothstep","enter":{"seconds":0.12},"exit":{"curve":"linear"}
                """)).transitions().get("scan");
        var enter = rule.resolve(true, .3, RigProfile.Curve.LINEAR);
        var exit = rule.resolve(false, .3, RigProfile.Curve.LINEAR);
        if (enter.seconds() != .12 || enter.curve() != RigProfile.Curve.SMOOTHSTEP
                || enter.secondsSource() != RigProfile.Source.DIRECTION || enter.curveSource() != RigProfile.Source.ROLE
                || exit.seconds() != .4 || exit.curve() != RigProfile.Curve.LINEAR
                || exit.secondsSource() != RigProfile.Source.ROLE || exit.curveSource() != RigProfile.Source.DIRECTION)
            throw new AssertionError("Directional precedence");
        var partial = parse(base.formatted("\"enter\":{\"seconds\":0}")).transitions().get("scan");
        var inherited = partial.resolve(false, .3, RigProfile.Curve.SMOOTHSTEP);
        if (inherited.seconds() != .3 || inherited.curve() != RigProfile.Curve.SMOOTHSTEP
                || inherited.secondsSource() != RigProfile.Source.HOST || partial.resolve(true, .3, RigProfile.Curve.LINEAR).seconds() != 0)
            throw new AssertionError("Directional fallback");
        for (String bad : List.of("null", "{}", "1", "{\"seconds\":-1}", "{\"seconds\":61}",
                "{\"curve\":\"bad\"}", "{\"seconds\":\"1\"}", "{\"enter\":{}}"))
            reject(() -> parse(base.formatted("\"exit\":" + bad)));

        // Mid-tick reversals with different curves must preserve the displayed pose.
        for (var initial : RigProfile.Curve.values()) {
            var other = initial == RigProfile.Curve.LINEAR ? RigProfile.Curve.SMOOTHSTEP : RigProfile.Curve.LINEAR;
            var spring = new PoseBlend();
            spring.advance(0, true, .18, initial);
            float before = spring.sample(.8);
            float slope = before - spring.sample(.799);
            spring.advance(.8, false, .3, other);
            if (Math.abs(spring.sample(0) - before) > 1e-6 || Math.abs(spring.sample(.001) - before - slope) > 1e-5)
                throw new AssertionError("Visible jump switching from " + initial);
            for (int i = 0; i < 50; i++) {
                float end = spring.sample(.25);
                spring.advance(.25, i % 2 == 0, i % 2 == 0 ? .025 : 1.5, i % 2 == 0 ? initial : other);
                if (!Float.isFinite(end) || end < 0 || end > 1 || Math.abs(end - spring.sample(0)) > .0002)
                    throw new AssertionError("Discontinuous interrupted blend");
            }
            if (spring.sample(300) != 0) throw new AssertionError("Did not settle");
        }
    }

    private static void checkMarkers() {
        var json = JSON.replace("\"version\":1,", """
                "version":1, "markers":[
                  {"clip":"ready","time":1,"name":"end"},
                  {"clip":"ready","time":0,"name":"start","socket":"display"},
                  {"clip":"ready","time":0.5,"name":"pulse"},
                  {"clip":"ready","time":0.5,"name":"echo"}],
                """);
        var profile = parse(json);
        reject(() -> parse(json.replace("echo", "pulse")));
        reject(() -> parse(json.replace("0.5", "-1")));
        reject(() -> parse(json.replace("\"socket\":\"display\"", "\"socket\":\"absent\"")));
        reject(() -> parse(json.replace("\"ready\",\"time\"", "\"absent\",\"time\"")).validate(PARENTS, Set.of("ready")));
        var timeline = new MarkerTimeline();
        var first = new MarkerTimeline.Playhead("a", "ready", 1, 0, true, true);
        var start = timeline.sample(profile, List.of(first));
        check(start, "start");
        check(timeline.sample(profile, List.of(first)));
        check(timeline.sample(profile, List.of(new MarkerTimeline.Playhead("a", "ready", 1, 18, true, true))), "pulse", "echo");
        check(timeline.sample(profile, List.of(first)), "end", "start");
        check(timeline.sample(profile, List.of(new MarkerTimeline.Playhead("a", "ready", 1, 11, true, false))));
        check(timeline.sample(profile, List.of(new MarkerTimeline.Playhead("a", "ready", 1, 15, true, true))));
        var second = new MarkerTimeline.Playhead("b", "ready", 2, 10, false, true);
        check(timeline.sample(profile, List.of(second)), "start", "pulse", "echo");
        check(timeline.sample(profile, List.of(new MarkerTimeline.Playhead("b", "ready", 2, 0, false, true))));
        check(timeline.sample(profile, List.of(second)));
        check(timeline.sample(profile, List.of(new MarkerTimeline.Playhead("b", "ready", 3, 0, false, true))), "start");
        timeline.suspend();
        check(timeline.sample(profile, List.of(second)));
        check(timeline.sample(parse(json), List.of(first)));
        var frame = new MotionFrame<>(new MotionFrame.Time(1, 0, 0), "pose", MotionFrame.Rotation.ZERO, 1,
                new ImpulseTrack.Sample(0, 0, 0, 0), Map.of("display", new SocketTransform(new org.joml.Matrix4f())), start);
        var debug = new MotionDiagnostics<String>(2);
        debug.capture(profile, frame, List.of());
        debug.capture(profile, frame, List.of());
        var next = new MotionFrame<>(new MotionFrame.Time(2, 1, 0), "next", frame.camera(), 1, frame.impulse());
        var third = new MotionFrame<>(new MotionFrame.Time(3, 2, 0), "third", frame.camera(), 1, frame.impulse());
        if (debug.size() != 1) throw new AssertionError("Repeated capture");
        debug.capture(profile, next, List.of());
        debug.step(10);
        debug.capture(profile, third, List.of());
        if (debug.selected().frame() != frame || debug.lastMarker() != debug.selected() || !debug.frozen())
            throw new AssertionError("Frozen history changed");
        debug.step(-1);
        if (debug.selected().frame() != next || debug.lastMarker().frame() != frame) throw new AssertionError("Lost cue");
        debug.resume();
        debug.capture(profile, third, List.of());
        if (debug.lastMarker() != null || debug.size() != 2) throw new AssertionError("Unbounded history");
        debug.clear();
        if (debug.selected() != null) throw new AssertionError("Stale snapshot");
        var bus = new MarkerBus<String, String>();
        var seen = new java.util.ArrayList<String>();
        try (var ignored = bus.subscribe(event -> {
            if (event.socket().orElseThrow() != frame.sockets().get("display") || event.frame() != frame)
                throw new AssertionError("Wrong marker snapshot");
            seen.add(event.source());
        })) {
            bus.publish("scanner", frame);
        }
        bus.publish("stale", frame);
        if (!seen.equals(List.of("scanner"))) throw new AssertionError("Subscription leak");
    }

    private static void check(List<MarkerTimeline.Hit> hits, String... names) {
        if (!hits.stream().map(h -> h.marker().name()).toList().equals(List.of(names)))
            throw new AssertionError("Bad crossings " + hits);
    }

    public static void run() {
        checkTransitions();
        checkMarkers();
        var registry = new RigRegistry();
        var fallback = parse(JSON);
        var handle = registry.register(fallback);
        if (registry.require(ID) != handle || handle.get() != fallback
                || !handle.resource().toString().equals("example:ctrlmotion/rigs/tools/scanner.json"))
            throw new AssertionError("Incorrect registration");
        reject(() -> registry.register(fallback));
        var other = ResourceLocation.parse("other:tools/scanner");
        var independent = registry.register(RigProfileJson.read(other, new StringReader(JSON)));
        if (registry.ids().size() != 2 || registry.find(other).orElseThrow() == handle)
            throw new AssertionError("Namespace collision");
        var changed = JSON.replace("ready", "waiting");
        var clips = Set.of("waiting");
        handle.replace(parse(changed), PARENTS, clips);
        var active = handle.get();
        var transition = active.transitions().get("scan");
        if (transition.apply(.25) != .15625 || transition.duration(.2) != .4
                || active.hands().get("grip").strength() != .75 || active.aimSocket().eyeOffset().y != 1
                || !active.layers().getFirst().clip().equals("waiting") || !independent.get().layer("rest").clip().equals("ready"))
            throw new AssertionError("Incorrect profile data");
        handle.replace(parse(changed), PARENTS, clips);
        reject(() -> handle.replace(fallback, PARENTS, clips));
        reject(() -> handle.replace(parse(changed.replace("handle", "lower")), PARENTS, clips));
        reject(() -> handle.replace(parse(changed.replace("screen", "absent")), PARENTS, clips));
        reject(() -> parse(JSON.replace("0.75", "1.5")));
        reject(() -> parse(JSON.replace("[0,-6,0]", "[0,-6]")));
        reject(() -> parse(JSON.replace("rest", "scan")));
        reject(() -> parse(JSON.replace("seconds", "frames")));
        reject(() -> parse(JSON.replace("version\":1", "version\":2")));
        if (handle.get() != active) throw new AssertionError("Invalid or identical reload replaced a live profile");
        handle.reset();
        if (handle.get() != fallback) throw new AssertionError("Failed to recover defaults");
    }
}
