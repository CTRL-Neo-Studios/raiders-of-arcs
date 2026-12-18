package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.mojang.logging.LogUtils;
import dev.ctrlneo.roa.Roa;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;

/** Packaged solely in the instrumented client verification jar. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class ImpactCheck {
    private static boolean done;
    private static final ImpactDecals marks = new ImpactDecals();
    private static long started = -1;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || !mc.isGameLoadFinished() || mc.getOverlay() != null) return;
        String projects = System.getProperty("motionprobe.fxProjects");
        if (projects != null) {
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
        marks.add(level, hit, Blocks.DIRT.defaultBlockState(), style);
        expect(1);
        marks.tick(level);
        expect(0);
        marks.add(level, hit, stone, style);
        expect(1);
        started = level.getGameTime();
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
