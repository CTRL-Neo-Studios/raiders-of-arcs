package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.mojang.logging.LogUtils;
import dev.ctrlneo.ctrlmotion.api.SocketTransform;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.client.EffectQuality;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import org.joml.Matrix4f;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Packaged solely in the instrumented client verification jar. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class ImpactCheck {
    private static boolean done;
    private static final ImpactDecals marks = new ImpactDecals();
    private static long started = -1;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || System.getProperty("motionprobe.benchmark") != null || !mc.isGameLoadFinished() || mc.getOverlay() != null) return;
        String projects = System.getProperty("motionprobe.fxProjects");
        if (projects != null) {
            verifyBadResources(mc);
            verifyProjects(Path.of(projects), "rattler", List.of("muzzle_fire", "cartridge_eject", "tracer"));
            verifyProjects(Path.of(projects), "kettle", List.of("muzzle_fire", "muzzle_burst_smoke",
                    "muzzle_residue_smoke", "cartridge_eject_smoke", "bottle_steam", "tracer"));
            verifyProjects(Path.of(projects), "impact", List.of("chips", "dust", "shards", "soil", "sparks", "splinters"));
            verifyProjects(Path.of(projects), "ferro", List.of("muzzle_fire", "muzzle_burst_smoke",
                    "muzzle_residue_smoke", "cartridge_eject_smoke", "tracer"));
            done = true;
            return;
        }
        if (!"Owner".equals(System.getProperty("motionprobe.role")) || mc.player == null
                || mc.level == null || mc.player.tickCount < 200) return;
        var level = mc.level;
        if (started >= 0) {
            if (level.getGameTime() - started < 2) return;
            marks.tick(level);
            expect(0);
            LogUtils.getLogger().info("Impact decal limits verified (24/chunk, 192 total), chunk unload, replacement and expiry");
            done = true;
            return;
        }
        var floor = mc.player.blockPosition().below();
        var stone = Blocks.STONE.defaultBlockState();
        if (level.getBlockState(floor) != stone) return;
        var style = new ImpactProfiles.Decal(ResourceLocation.withDefaultNamespace("test"), null, .2f, 2, 1, 0, 0, 0);
        for (int i = 0; i < 9; i++) {
            var block = floor.offset(i * 16, 0, 0);
            for (int j = 0; j < 36; j++) {
                var point = Vec3.atLowerCornerOf(block).add(.1 + j % 6 * .16, 1, .1 + j / 6 * .16);
                marks.add(level, new BlockHitResult(point, Direction.UP, block, false), stone, style);
            }
            expect(Math.min(192, (i + 1) * 24));
        }
        marks.unload(new ChunkPos(floor.offset(128, 0, 0)));
        expect(168);
        marks.clear();
        var hit = new BlockHitResult(floor.getCenter().add(0, .5, 0), Direction.UP, floor, false);
        checkBudgets(level, hit, style);
        marks.add(level, hit, Blocks.DIRT.defaultBlockState(), style);
        expect(1);
        marks.tick(level);
        expect(0);
        marks.add(level, hit, stone, style);
        expect(1);
        started = level.getGameTime();
    }

    private static void checkBudgets(ClientLevel level, BlockHitResult hit, ImpactProfiles.Decal style) {
        var config = RoaConfig.CLIENT;
        // The peer script also runs an independent minimal-particles preview at this point.
        var particles = Minecraft.getInstance().options.particles();
        var previous = particles.get();
        try {
            particles.set(ParticleStatus.ALL);
            config.particleQuality.set(RoaConfig.Client.ParticleQuality.REDUCED);
            if (EffectQuality.trails() != 24 || EffectQuality.cartridges(30) != 10) throw new AssertionError("Reduced budgets");
            particles.set(ParticleStatus.MINIMAL);
            if (EffectQuality.trails() != 0 || EffectQuality.cartridges(30) != 0) throw new AssertionError("Vanilla cap");
            particles.set(ParticleStatus.ALL);
            config.maxCartridges.set(2);
            config.showTrails.set(false);
            if (EffectQuality.trails() != 0 || EffectQuality.cartridges(30) != 2) throw new AssertionError("User budgets");
            config.particleQuality.set(RoaConfig.Client.ParticleQuality.MINIMAL);
            if (EffectQuality.cartridges(30) != 0) throw new AssertionError("Minimal cartridges");
            var stone = Blocks.STONE.defaultBlockState();
            for (int i = 0; i < 4; i++) {
                var next = new BlockHitResult(hit.getLocation().add(i * .1, 0, 0), Direction.UP, hit.getBlockPos(), false);
                marks.add(level, next, stone, style);
            }
            expect(4);
            config.maxDecalsPerChunk.set(2);
            marks.tick(level);
            expect(2);
            config.maxDecals.set(1);
            marks.tick(level);
            expect(1);
            config.maxDecals.set(0);
            marks.tick(level);
            marks.add(level, hit, stone, style);
            expect(0);
        } finally {
            particles.set(previous);
            config.maxDecals.set(192);
            config.maxDecalsPerChunk.set(24);
            config.maxCartridges.set(30);
            config.showTrails.set(true);
            config.particleQuality.set(RoaConfig.Client.ParticleQuality.AUTO);
        }
    }

    private static void verifyBadResources(Minecraft mc) {
        // Exercise the same per-binding failure path used by hand previews. These failures are intentional.
        var malformed = FXHelper.fileLocation(ResourceLocation.parse("motionprobe:malformed"));
        if (mc.getResourceManager().getResource(malformed).isEmpty())
            throw new AssertionError("Missing malformed FX fixture");
        var profile = EffectProfiles.parse(GsonHelper.parse("""
                {"version":1,"effects":{
                  "missing":{"type":"flash","event":"test","socket":"muzzle","fx":"motionprobe:missing"},
                  "malformed":{"type":"flash","event":"test","socket":"muzzle","fx":"motionprobe:malformed"},
                  "typo":{"type":"smoke","event":"test","socket":"typo","fx":"roa:rattler/muzzle_burst_smoke"},
                  "good":{"type":"smoke","event":"test","socket":"muzzle","fx":"roa:rattler/muzzle_burst_smoke"}
                }}
                """));
        var style = new PhotonEffects(ResourceLocation.parse("roa:rattler"), profile.effects(), EffectProfiles.Visibility.FIRST_PERSON);
        var sockets = Map.of("muzzle", new SocketTransform(new Matrix4f()));
        style.tracks.forEach(track -> track.preview = true);
        style.update(1, sockets, List.of());
        if (!style.needsWorld() || style.tracks.stream().filter(t -> t.failed == FXHelper.generation()).count() != 3)
            throw new AssertionError("Bad resources disabled a sibling or escaped isolation");
        style.update(2, sockets, List.of());
        if (style.needsWorld()) throw new AssertionError("Failed preview retriggered");
        style.clear();
        try {
            ImpactProfiles.parse(GsonHelper.parse("""
                    {"version":1,"materials":{"default":{"decal":"unknown"}}}
                    """), mc.getResourceManager());
            throw new AssertionError("Invalid material reference accepted");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("Unknown decal")) throw expected;
        }
        LogUtils.getLogger().info("Verified Photon missing/malformed files, unknown socket and invalid material isolation");
    }

    private static void expect(int expected) {
        if (marks.size() != expected) throw new AssertionError("Expected " + expected + " marks, got " + marks.size());
    }

    private static void verifyProjects(Path root, String folder, List<String> names) {
        for (String name : names) {
            var project = new FXProject();
            try {
                project.deserializeNBT(RegistryAccess.EMPTY, NbtIo.read(root.resolve(folder).resolve(name + ".fxproj")));
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
            var id = ResourceLocation.fromNamespaceAndPath(Roa.MODID, folder + "/" + name);
            var game = FXHelper.getFX(id);
            if (!project.getKnownAs().contains(id) || game == null ||
                    !project.getFx().serializeNBT(RegistryAccess.EMPTY).equals(game.serializeNBT(RegistryAccess.EMPTY)))
                throw new AssertionError("Project and game export differ for " + id);
        }
        LogUtils.getLogger().info("Verified {} Photon {} projects against the loaded effects", names.size(), folder);
    }
}
