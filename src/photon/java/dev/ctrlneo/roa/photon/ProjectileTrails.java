package dev.ctrlneo.roa.photon;

import com.mojang.logging.LogUtils;
import dev.ctrlneo.ctrlmotion.api.SocketTransform;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.client.EffectQuality;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.RoaRigProfiles;
import dev.ctrlneo.roa.foundation.entity.BulletEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class ProjectileTrails {
    private static final int MAX_STEP_SQUARED = 16 * 16;
    private static final Map<BulletEntity, ProjectileRibbon> active = new IdentityHashMap<>();
    private static final Map<BulletEntity, Vec3> spawns = new IdentityHashMap<>();
    private static final Map<BulletEntity, ProjectileRibbon> launches = new IdentityHashMap<>();
    private static final Set<ResourceLocation> failed = new HashSet<>();
    private static final Set<ResourceLocation> invalidSockets = new HashSet<>();
    private static ProjectileRibbon preview;
    private static Vec3 previewStep;
    private static int previewTicks;

    static void register() {
        BulletEntity.setTracerRenderer(ProjectileTrails::sample);
    }

    private static int budget() {
        return PhotonEffects.enabled() ? EffectQuality.trails() : 0;
    }

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof BulletEntity bullet)
            spawns.put(bullet, bullet.position());
    }

    private static boolean sample(BulletEntity bullet, Vec3 start) {
        if (EffectQuality.trails() == 0) {
            remove(bullet);
            return true; // Suppress the simple tracer too.
        }
        var level = Minecraft.getInstance().level;
        var ribbon = active.get(bullet);
        // A busy client can process two ticks before its next draw. Preserve the first
        // segment until a render actually had an opportunity to resolve the socket.
        if (ribbon != null && launches.containsKey(bullet) && bullet.tickCount == 2
                && continuous(ribbon.head(), start) && !bullet.isRemoved() && budget() > 0) return true;
        // Several tracking updates can arrive between spawn and the first client tick.
        var spawn = spawns.remove(bullet);
        var step = bullet.tracerStep();
        var end = bullet.position();
        // Use server position samples after the launch. The client's per-axis velocity clamp
        // otherwise sends a diagonal ribbon off-screen between successive tracking updates.
        if (step.lengthSqr() > 0) {
            var tracked = bullet.getPositionCodec().getBase();
            if (bullet.tickCount == 1) {
                start = spawn == null ? start : spawn;
                end = start.add(step);
            } else if (ribbon != null) {
                start = ribbon.head();
                end = ribbon.trackedHead(tracked);
            }
        }
        if (level != bullet.level() || bullet.isRemoved() || budget() == 0 || !continuous(start, end)) {
            remove(bullet);
            return false;
        }
        // Small tracking corrections interpolate from the last visible head. Break on a teleport.
        if (ribbon != null && (!ribbon.alive() || !continuous(ribbon.head(), start) || !continuous(ribbon.head(), end))) {
            remove(bullet);
            ribbon = null;
        }
        if (ribbon == null) {
            if (active.size() + (preview == null ? 0 : 1) >= budget()) return true;
            var item = bullet.tracerItem();
            var tracer = EffectProfiles.tracer(item);
            if (tracer == null || invalidSockets.contains(item)) return false;
            var socket = EffectProfiles.tracerSocket(item);
            if (!RoaRigProfiles.declaresSocket(item, socket)) {
                invalidSockets.add(item);
                LogUtils.getLogger().warn("Unknown tracer socket {} on {}. Using simple particles until reload", socket, item);
                return false;
            }
            ribbon = create(tracer, level, start);
            if (ribbon == null) return false;
            active.put(bullet, ribbon);
        }
        ribbon.sample(end);
        // Tracking can start halfway through flight. Only a new, nearby segment may use a held socket.
        if (bullet.tickCount == 1 && bullet.getOwner() instanceof Player owner
                && start.distanceToSqr(owner.getEyePosition()) < 9) {
            launches.put(bullet, ribbon);
        }
        return true;
    }

    @SubscribeEvent
    public static void beginTick(ClientTickEvent.Pre event) {
        if (Minecraft.getInstance().isPaused()) return;
        launches.entrySet().removeIf(entry -> {
            // AFTER_ENTITIES runs even when the hand pass was skipped. Retry only the
            // unresolved launch, and never stall a hidden or off-screen shot indefinitely.
            if (!entry.getValue().launched() && entry.getKey().tickCount < 2) return false;
            entry.getValue().setHandPass(false);
            return true;
        });
    }

    private static boolean matches(BulletEntity bullet, Player player, ResourceLocation item) {
        return bullet.getOwner() == player && item.equals(bullet.tracerItem());
    }

    static boolean needsWorldSocket(Player player, ResourceLocation item) {
        for (var bullet : launches.keySet()) if (matches(bullet, player, item)) return true;
        return false;
    }

    static void worldLaunch(Player player, ResourceLocation item, Map<String, SocketTransform> sockets) {
        if (launches.isEmpty()) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        launches.forEach((bullet, ribbon) -> {
            if (!matches(bullet, player, item)) return;
            var socket = sockets.get(EffectProfiles.tracerSocket(item));
            if (socket != null) ribbon.anchorLaunch(camera.add(socket.origin()), socket.direction(new Vec3(0, 0, -1)));
        });
    }

    @SubscribeEvent
    public static void beforeParticles(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || launches.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        launches.values().forEach(ribbon -> ribbon.setHandPass(false));
        if (player == null || event.getCamera().getEntity() != player || event.getCamera().isDetached()) return;
        var hand = player.getMainArm() == HumanoidArm.RIGHT
                ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        var selected = GunAnimationStateManager.mainView(player.getMainHandItem(), hand);
        if (selected == null || selected.state().frame() == null) return;
        var state = selected.state();
        var item = BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem());
        launches.forEach((bullet, ribbon) -> {
            if (!matches(bullet, player, item)) return;
            String socket = EffectProfiles.tracerSocket(item);
            if (!state.frame().sockets().containsKey(socket)) return;
            ribbon.setHandPass(true);
            state.effects().requestView(view -> ribbon.drawLaunch(view, socket));
        });
    }

    private static boolean continuous(Vec3 from, Vec3 to) {
        return from.distanceToSqr(to) <= MAX_STEP_SQUARED;
    }

    private static ProjectileRibbon create(ResourceLocation id, ClientLevel level, Vec3 origin) {
        if (id == null || failed.contains(id) || active.size() + (preview == null ? 0 : 1) >= budget()) return null;
        try {
            return ProjectileRibbon.create(id, level, origin);
        } catch (RuntimeException bad) {
            failed.add(id);
            LogUtils.getLogger().warn("Cannot start trail {}. Using default particles until resource reload", id, bad);
            return null;
        }
    }

    static boolean preview(ResourceLocation id) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        var camera = mc.gameRenderer.getMainCamera();
        var middle = camera.getPosition().add(new Vec3(camera.getLookVector()).scale(5));
        var left = new Vec3(camera.getLeftVector());
        stopPreview();
        preview = create(id, mc.level, middle.add(left.scale(4)));
        previewStep = left.scale(-.4);
        previewTicks = 20;
        return preview != null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        int limit = budget();
        var it = active.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var bullet = entry.getKey();
            if (bullet.isRemoved() || bullet.level() != mc.level || !entry.getValue().alive()
                    || active.size() > limit) {
                launches.remove(bullet);
                entry.getValue().stop();
                it.remove();
            }
        }
        if (preview != null) {
            if (previewTicks-- <= 0 || active.size() >= limit || !preview.alive()) stopPreview();
            else preview.sample(preview.head().add(previewStep));
        }
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof BulletEntity bullet) remove(bullet);
    }

    private static void remove(BulletEntity bullet) {
        spawns.remove(bullet);
        launches.remove(bullet);
        var ribbon = active.remove(bullet);
        if (ribbon != null) ribbon.stop();
    }

    private static void stopPreview() {
        if (preview != null) preview.stop();
        preview = null;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    static void clear() {
        active.values().forEach(ProjectileRibbon::stop);
        active.clear();
        spawns.clear();
        launches.clear();
        stopPreview();
        failed.clear();
        invalidSockets.clear();
    }
}
