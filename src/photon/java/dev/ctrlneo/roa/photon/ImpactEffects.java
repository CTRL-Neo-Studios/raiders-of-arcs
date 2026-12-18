package dev.ctrlneo.roa.photon;

import com.lowdragmc.photon.client.fx.FXHelper;
import com.mojang.logging.LogUtils;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.client.EffectQuality;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class ImpactEffects {
    private static final LinkedHashSet<Integer> seen = new LinkedHashSet<>();
    private static final Set<ResourceLocation> failed = new HashSet<>();
    private static final ArrayDeque<SocketBurst> bursts = new ArrayDeque<>();
    private static final ImpactDecals marks = new ImpactDecals();
    private static final boolean PROBE = Boolean.getBoolean("motionprobe.photon");

    static void receive(ImpactPacket packet) {
        var level = Minecraft.getInstance().level;
        var hit = packet.hit();
        if (level == null || !PhotonEffects.enabled() || !level.hasChunkAt(hit.getBlockPos())
                || Block.getId(level.getBlockState(hit.getBlockPos())) != packet.state()
                || !seen.add(packet.source())) return;
        if (seen.size() > 512) seen.removeFirst();
        var profile = EffectProfiles.impacts(packet.item());
        if (profile != null) play(level, profile, hit);
    }

    static ResourceLocation heldProfile() {
        var player = Minecraft.getInstance().player;
        return player == null ? null : EffectProfiles.impacts(BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()));
    }

    static String preview() {
        var mc = Minecraft.getInstance();
        var profile = heldProfile();
        if (!PhotonEffects.enabled() || profile == null || mc.level == null)
            return "Enable /weaponfx on and hold an item with an impact profile.";
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK)
            return "Look at a block within reach.";
        var surface = play(mc.level, profile, hit);
        return surface == null ? "No impact definition for " + profile
                : profile + " • " + surface.name() + " • " + surface.effects();
    }

    private static int limit() {
        if (!RoaConfig.CLIENT.impactParticles.get()) return 0;
        return EffectQuality.budget(RoaConfig.CLIENT.maxImpactEmitters.get(), 16);
    }

    private static ImpactProfiles.Surface play(ClientLevel level, ResourceLocation profile, BlockHitResult hit) {
        var state = level.getBlockState(hit.getBlockPos());
        if (state.isAir() || hit.isInside()) return null;
        var material = ImpactProfiles.resolve(profile, state);
        if (material == null) return null;
        if (RoaConfig.CLIENT.impactDecals.get() && material.decal() != null)
            marks.add(level, hit, state, material.decal());
        var normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        var origin = hit.getLocation().add(normal.scale(.012));
        int budget = limit();
        if (PROBE) LogUtils.getLogger().info("Impact {} {} marks={} budget={}", material.name(), hit.getDirection(), marks.size(), budget);
        if (budget == 0) return material;
        for (var id : material.effects()) {
            if (failed.contains(id)) continue;
            try {
                var fx = FXHelper.getFX(id);
                if (fx == null) throw new IllegalArgumentException("Missing Photon effect " + id);
                var emitter = SocketBurst.template(fx.getFxData(), id);
                var rotation = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), normal.toVector3f());
                var burst = new SocketBurst(emitter, origin, id.getPath(), rotation, false);
                trim(budget - 1);
                burst.play(level);
                bursts.addLast(burst);
            } catch (RuntimeException bad) {
                failed.add(id);
                LogUtils.getLogger().warn("Skipping impact effect {} until resource reload", id, bad);
            }
        }
        return material;
    }

    private static void trim(int limit) {
        while (bursts.size() > limit) bursts.removeFirst().stopEffect(true);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        if (!PhotonEffects.enabled()) {
            if (!seen.isEmpty() || !bursts.isEmpty() || marks.size() > 0) clear();
            return;
        }
        bursts.removeIf(SocketBurst::finished);
        trim(limit());
        if (RoaConfig.CLIENT.impactDecals.get()) marks.tick(mc.level);
        else marks.clear();
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && marks.size() > 0)
            marks.draw(event);
    }

    @SubscribeEvent
    public static void unload(ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) marks.unload(event.getChunk().getPos());
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    static void clear() {
        seen.clear();
        failed.clear();
        marks.clear();
        trim(0);
    }
}
