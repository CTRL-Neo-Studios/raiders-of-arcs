package dev.ctrlneo.motionprobe;

import com.mojang.logging.LogUtils;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.RoaItems;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.item.ItemDisplayContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/** Separate from the screenshot and per-particle logging run. Same script for both renderers. */
final class EffectBenchmark {
    private static final List<Long> cold = new ArrayList<>(), sustained = new ArrayList<>();
    private static long previous;
    private static int warmup, ticks, peak, slot, age;
    private static int fps, flashes, smoke;
    private static ParticleStatus particles;
    private static boolean vsync;
    private static CompletableFuture<Void> reload;
    private static FirstPersonEffects.Style previousStyle;

    static void frame() {
        if (ticks == 0 || reload != null) return;
        long now = System.nanoTime();
        if (previous != 0) {
            if (ticks <= 20) cold.add(now - previous);
            if (ticks >= 31) sustained.add(now - previous);
        }
        previous = now;
    }

    static boolean tick(Minecraft mc) {
        if (mc.screen != null) return false;
        var player = mc.player;
        var stack = player.getMainHandItem();
        if (warmup == 0) {
            if (!stack.is(RoaItems.RATTLER.get())) return false;
            particles = mc.options.particles().get();
            fps = mc.options.framerateLimit().get();
            vsync = mc.options.enableVsync().get();
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(260);
            mc.options.particles().set(ParticleStatus.ALL);
            RoaConfig.CLIENT.photonEffects.set(PeerRun.BENCHMARK.equals("photon"));
            player.setXRot(12);
        }
        if (++warmup == 50) PeerRun.signal("ready" + PeerRun.ROLE, "yes");
        if (ticks == 0 && PeerRun.read("burst").isEmpty()) return false;
        var view = GunAnimationStateManager.mainView(stack, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND);
        var fx = view == null ? null : view.state().effects();
        if (reload == null) {
            ticks++;
            if (fx != null) peak = Math.max(peak, fx.shellCount());
            if (PeerRun.read("reload").isEmpty()) return false;
            if (fx == null || fx.flashFrames() == 0 || fx.smokeRequests() == 0 || peak == 0 || peak > 30)
                throw new AssertionError("Expected Rattler flash, smoke and bounded cartridges, peak=" + peak);
            String result = PeerRun.BENCHMARK + " " + PeerRun.ROLE + " cold " + report(cold)
                    + " sustained " + report(sustained) + " peakShells=" + peak;
            LogUtils.getLogger().info("FX benchmark {}", result);
            PeerRun.signal("timings" + PeerRun.ROLE, result);
            previousStyle = fx.style();
            reload = mc.reloadResourcePacks();
            return false;
        }
        if (!reload.isDone()) return false;
        reload.join();
        if (previousStyle == null || previousStyle.activeCartridges() != 0)
            throw new AssertionError("Old cartridge runtime survived resource reload");
        if (++age == 28) {
            if (fx == null) throw new AssertionError("Missing hand playback for " + stack);
            flashes = fx.flashFrames();
            smoke = fx.smokeRequests();
            PeerRun.signal("fire" + PeerRun.ROLE + slot, "yes");
        }
        if (age < 50) return false;
        if (fx == null || fx.style() == null || fx.style() == previousStyle
                || fx.smokeRequests() <= smoke || fx.flashFrames() <= flashes
                || (fx.style().flashFrames() > 0) != PeerRun.BENCHMARK.equals("photon"))
            throw new AssertionError("Missing " + PeerRun.BENCHMARK + " effects after reload for " + stack);
        LogUtils.getLogger().info("Verified {} after reload for {}", PeerRun.BENCHMARK, stack);
        if (++slot < 3) {
            player.getInventory().selected = slot;
            age = 0;
            return false;
        }
        RoaConfig.CLIENT.photonEffects.set(true);
        mc.options.particles().set(particles);
        mc.options.framerateLimit().set(fps);
        mc.options.enableVsync().set(vsync);
        return true;
    }

    private static String report(List<Long> samples) {
        if (samples.isEmpty()) throw new AssertionError("Missing frame samples");
        samples.sort(null);
        int n = samples.size();
        return String.format(Locale.ROOT, "n=%d median=%.2fms p95=%.2fms max=%.2fms", n,
                (samples.get((n - 1) / 2) + samples.get(n / 2)) / 2e6,
                samples.get((int) Math.ceil(.95 * n) - 1) / 1e6, samples.getLast() / 1e6);
    }
}
