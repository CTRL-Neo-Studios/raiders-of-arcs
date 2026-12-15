package dev.ctrlneo.ctrlmotion.api;

import net.minecraft.resources.ResourceLocation;

import java.io.StringReader;
import java.util.Map;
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

    public static void run() {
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
