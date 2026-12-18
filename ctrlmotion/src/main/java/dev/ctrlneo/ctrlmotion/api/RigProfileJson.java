package dev.ctrlneo.ctrlmotion.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Set;

/** Version 1 of assets/<namespace>/ctrlmotion/rigs/<path>.json. */
public final class RigProfileJson {
    private RigProfileJson() {}

    public static RigProfile read(ResourceLocation id, Reader reader) {
        try {
            var doc = JsonParser.parseReader(reader).getAsJsonObject();
            fields(doc, "version", "geometry", "texture", "animations", "root", "sockets", "layers",
                    "hands", "aim_socket", "transitions", "markers");
            if (number(doc.get("version"), "version") != 1) throw new IllegalArgumentException("Unsupported version");
            var sockets = new HashMap<String, String>();
            var names = object(doc, "sockets");
            for (String role : names.keySet()) sockets.put(role, text(names, role));
            var rig = new RigDefinition(id, asset(doc, "geometry"), asset(doc, "texture"), asset(doc, "animations"),
                    text(doc, "root"), sockets);

            var layers = new ArrayList<RigProfile.Layer>();
            if (!doc.has("layers") || !doc.get("layers").isJsonArray())
                throw new IllegalArgumentException("Expected a layers array");
            for (var entry : doc.getAsJsonArray("layers")) {
                var layer = entry.getAsJsonObject();
                fields(layer, "role", "clip", "mask", "optional");
                var mask = new ArrayList<String>();
                if (layer.has("mask")) {
                    for (var bone : layer.getAsJsonArray("mask")) mask.add(string(bone, "mask"));
                    if (mask.isEmpty()) throw new IllegalArgumentException("Empty mask");
                }
                if (layer.has("optional") && !layer.getAsJsonPrimitive("optional").isBoolean())
                    throw new IllegalArgumentException("optional must be a boolean");
                layers.add(new RigProfile.Layer(text(layer, "role"), text(layer, "clip"), mask,
                        layer.has("optional") && layer.get("optional").getAsBoolean()));
            }

            var transitions = new HashMap<String, RigProfile.Transition>();
            object(doc, "transitions").entrySet().forEach(entry -> {
                String path = "transitions." + entry.getKey();
                try {
                    var data = entry.getValue().getAsJsonObject();
                    fields(data, "seconds", "curve", "enter", "exit");
                    if (data.size() == 0) throw new IllegalArgumentException("Empty transition");
                    transitions.put(entry.getKey(), new RigProfile.Transition(
                            data.has("seconds") ? number(data.get("seconds"), "seconds") : null,
                            curve(data), direction(data, "enter"), direction(data, "exit")));
                } catch (RuntimeException bad) {
                    throw new IllegalArgumentException(path + " " + bad.getMessage(), bad);
                }
            });
            var hands = new HashMap<String, RigProfile.Hand>();
            object(doc, "hands").entrySet().forEach(entry -> {
                var hand = entry.getValue().getAsJsonObject();
                fields(hand, "target", "arm", "forearm", "wrist", "pole", "strength");
                hands.put(entry.getKey(), new RigProfile.Hand(text(hand, "target"), text(hand, "arm"),
                        hand.has("forearm") ? text(hand, "forearm") : null, vector(hand, "wrist", null),
                        vector(hand, "pole", null), hand.has("strength") ? number(hand.get("strength"), "strength") : 1));
            });
            SocketBinding aim = null;
            if (doc.has("aim_socket")) {
                var socket = object(doc, "aim_socket");
                fields(socket, "bone", "forward", "up", "eye_offset");
                aim = new SocketBinding(text(socket, "bone"), vector(socket, "forward", SocketBinding.FORWARD),
                        vector(socket, "up", SocketBinding.UP), vector(socket, "eye_offset", Vec3.ZERO));
            }
            var markers = new ArrayList<RigProfile.Marker>();
            if (doc.has("markers")) {
                for (var entry : doc.getAsJsonArray("markers")) {
                    var m = entry.getAsJsonObject();
                    fields(m, "clip", "time", "name", "socket");
                    markers.add(new RigProfile.Marker(text(m, "clip"), number(m.get("time"), "time"),
                            text(m, "name"), m.has("socket") ? text(m, "socket") : null));
                }
            }
            return new RigProfile(rig, layers, transitions, hands, aim, markers);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Invalid rig " + id + " (" + ex.getMessage() + ")", ex);
        }
    }

    private static RigProfile.Curve curve(JsonObject data) {
        if (!data.has("curve")) return null;
        String value = text(data, "curve");
        try {
            return RigProfile.Curve.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException bad) {
            throw new IllegalArgumentException("Expected linear or smoothstep for curve, got " + value, bad);
        }
    }

    private static RigProfile.TransitionOverride direction(JsonObject role, String key) {
        if (!role.has(key)) return null;
        try {
            if (!role.get(key).isJsonObject()) throw new IllegalArgumentException("Expected an object");
            var data = role.getAsJsonObject(key);
            fields(data, "seconds", "curve");
            return new RigProfile.TransitionOverride(
                    data.has("seconds") ? number(data.get("seconds"), "seconds") : null, curve(data));
        } catch (RuntimeException bad) {
            throw new IllegalArgumentException(key + " " + bad.getMessage(), bad);
        }
    }

    private static void fields(JsonObject data, String... keys) {
        var allowed = Set.of(keys);
        for (String key : data.keySet())
            if (!allowed.contains(key)) throw new IllegalArgumentException("Unknown field " + key);
    }

    private static JsonObject object(JsonObject data, String key) {
        return data.has(key) ? data.getAsJsonObject(key) : new JsonObject();
    }

    private static ResourceLocation asset(JsonObject doc, String key) {
        String value = text(doc, key);
        if (!value.contains(":")) throw new IllegalArgumentException("Expected namespace for " + key);
        return ResourceLocation.parse(value);
    }

    private static String text(JsonObject data, String key) {
        return string(data.get(key), key);
    }

    private static String string(JsonElement value, String key) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank()) throw new IllegalArgumentException("Expected a name for " + key);
        return value.getAsString();
    }

    private static double number(JsonElement value, String key) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                || !Double.isFinite(value.getAsDouble())) throw new IllegalArgumentException("Invalid number " + key);
        return value.getAsDouble();
    }

    private static Vec3 vector(JsonObject data, String key, Vec3 fallback) {
        if (!data.has(key)) return fallback;
        var xyz = data.getAsJsonArray(key);
        if (xyz.size() != 3) throw new IllegalArgumentException("Expected XYZ for " + key);
        return new Vec3(number(xyz.get(0), key), number(xyz.get(1), key), number(xyz.get(2), key));
    }
}
