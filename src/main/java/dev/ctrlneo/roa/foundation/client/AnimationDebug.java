package dev.ctrlneo.roa.foundation.client;

import com.mojang.logging.LogUtils;
import dev.ctrlneo.ctrlmotion.api.MotionDiagnostics;
import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;

/** Opt-in host UI. Only immutable sampled outputs enter the inspector. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class AnimationDebug {
    private static final MotionDiagnostics<GunPlayback.Pose> history = new MotionDiagnostics<>(240);
    private static boolean enabled;
    private static String page = "layers";

    private AnimationDebug() {}

    static void capture(MotionFrame<GunPlayback.Pose> frame, GunAzItemAnimator animator, ItemStack stack, GunPlayback playback) {
        if (!enabled || history.frozen()) return;
        var blends = new ArrayList<MotionDiagnostics.Blend>(6);
        playback.inspect(blends);
        animator.inspectFades(blends);
        history.capture(animator.profile(), frame, animator.inspect(stack), blends);
    }

    static void reset() { history.clear(); }
    static void disable() { enabled = false; page = "layers"; reset(); }

    public static MotionDiagnostics.Snapshot<GunPlayback.Pose> selected() { return history.selected(); }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        var root = Commands.literal("ctrlmotion").executes(ctx -> {
            if (enabled) disable();
            else enabled = true;
            return 1;
        });
        for (String name : List.of("layers", "sockets", "transitions")) {
            root.then(Commands.literal(name).executes(ctx -> {
                enabled = true;
                page = name;
                return 1;
            }));
        }
        root.then(Commands.literal("off").executes(ctx -> { disable(); return 1; }));
        root.then(Commands.literal("live").executes(ctx -> { enabled = true; history.resume(); return 1; }));
        root.then(Commands.literal("freeze").executes(ctx -> step(0)));
        for (String direction : List.of("back", "next")) {
            int sign = direction.equals("back") ? 1 : -1;
            root.then(Commands.literal(direction).executes(ctx -> step(sign))
                    .then(Commands.argument("frames", integer(1, 240))
                            .executes(ctx -> step(sign * getInteger(ctx, "frames")))));
        }
        root.then(Commands.literal("dump").executes(ctx -> {
            if (selected() == null) return step(0);
            LogUtils.getLogger().info("CtrlMotion diagnostics\n{}", String.join("\n", lines(true)));
            ctx.getSource().sendSuccess(() -> Component.literal("CtrlMotion snapshot written to logs/latest.log"), false);
            return 1;
        }));
        event.getDispatcher().register(root);
    }

    private static int step(int frames) {
        if (selected() == null) {
            Minecraft.getInstance().gui.getChat().addMessage(Component.literal("Use /ctrlmotion layers with a first-person item first."));
            return 0;
        }
        history.step(frames);
        return 1;
    }

    private static String format(String pattern, Object... values) {
        return String.format(Locale.ROOT, pattern, values);
    }

    private static List<String> lines(boolean dump) {
        var sample = selected();
        if (sample == null) return List.of("CtrlMotion  /  Waiting for a first-person rig");
        var frame = sample.frame();
        var rig = sample.profile().rig();
        var pose = frame.pose();
        var camera = frame.camera();
        var kick = frame.impulse();
        var out = new ArrayList<String>();
        out.add("CtrlMotion  /  " + rig.id() + "  /  " + (history.frozen() ? "Frozen " + history.age() + "f" : "Live"));
        var error = RoaRigProfiles.error(rig.id());
        if (error != null) out.add("! Using previous profile • " + error);
        out.add(format("Frame %d   Tick %.2f   FOV ×%.3f", frame.time().frame(), frame.time().now(), frame.fovScale()));
        out.add(format("Aim %.0f%%   Sprint %.0f%%   Reload %.0f%%", pose.aim()*100, pose.sprint()*100, pose.reload()*100));
        if (page.equals("transitions") || dump) {
            out.add("Transitions   /   seconds and curve (source)");
            for (var blend : sample.blends()) {
                out.add(format("%s.%s   %.3f (%s)   %s (%s)", blend.role(), blend.entering() ? "enter" : "exit",
                        blend.seconds(), blend.secondsSource(), blend.curve().name().toLowerCase(Locale.ROOT),
                        blend.curveSource()));
            }
            if (!dump) return out;
        }
        out.add(format("Camera P/Y/R   %+.2f  %+.2f  %+.2f", camera.pitch(), camera.yaw(), camera.roll()));
        out.add(format("Kick  item %.2f %.2f  view %.2f %.2f", kick.itemPitch(), kick.itemYaw(),
                kick.cameraPitch(), kick.cameraYaw()));
        var last = history.lastMarker();
        if (last != null) {
            for (var hit : last.frame().markers()) {
                var marker = hit.marker();
                String cue = dump ? format("%s/%s %.3fs", hit.layer(), marker.name(), marker.time()) : marker.name();
                out.add("Cue #" + last.frame().time().frame() + "  " + cue
                        + (marker.socket() == null ? "" : " @ " + marker.socket()));
            }
        }
        if (page.equals("layers") || dump) {
            out.add("Layers   /   weight and local seconds");
            for (var layer : sample.layers()) {
                String prefix = layer.state().equals("missing") ? "! " : "";
                String clip = !dump && layer.clip().startsWith("weapon.") ? layer.clip().substring(7) : layer.clip();
                String timing = !dump && layer.state().equals("stopped") ? format("%.2fs", layer.length()/20)
                        : format("%.2f/%.2f", layer.tick()/20, layer.length()/20);
                out.add(prefix + format("%s %.0f%%  %s  %s  %s", layer.role(), 100 * layer.weight(),
                        clip, layer.state(), timing));
                if (dump) out.add("  mask " + sample.profile().layer(layer.role()).mask());
            }
        }
        if (page.equals("sockets") || dump) {
            out.add("Sockets   /   model pixels X Y Z");
            for (var name : rig.sockets().keySet().stream().sorted().toList()) {
                var socket = frame.sockets().get(name);
                String label = name + " → " + rig.sockets().get(name);
                if (socket == null) out.add("! " + label + " unavailable");
                else {
                    var p = socket.origin().scale(16);
                    out.add(label + format("   %.2f  %.2f  %.2f", p.x, p.y, p.z));
                    if (dump) out.add(socket.matrix().toString());
                }
            }
            if (dump) out.add("Hand bindings " + sample.profile().hands());
        }
        return out;
    }

    @SubscribeEvent
    public static void overlay(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!enabled || mc.options.hideGui || mc.player == null) return;
        var gui = event.getGuiGraphics();
        var font = mc.font;
        var rows = lines(false);
        int width = Math.min(gui.guiWidth() / (page.equals("transitions") ? 1 : 2) - 16, rows.stream().mapToInt(font::width).max().orElse(0));
        int limit = Math.min(rows.size(), (gui.guiHeight() - 30) / 10);
        gui.fill(4, 4, width + 14, 12 + limit * 10, 0xc0141b25);
        gui.fill(4, 4, 6, 12 + limit * 10, history.frozen() ? 0xfff6bb56 : 0xff55dbca);
        for (int i = 0; i < limit; i++) {
            String row = rows.get(i);
            int color = row.startsWith("!") ? 0xffff8577 : row.startsWith("Cue") ? 0xffffce79 :
                    i == 0 || row.contains("   /   ") ? 0xff78e8dd : 0xffeef4fb;
            if (font.width(row) > width) row = font.plainSubstrByWidth(row, width - font.width("…")) + "…";
            gui.drawString(font, row, 10, 8 + i * 10, color, false);
        }
    }
}
