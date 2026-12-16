package dev.ctrlneo.roa.photon;

import com.mojang.logging.LogUtils;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.entity.BulletEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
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
    private static final Set<ResourceLocation> failed = new HashSet<>();
    private static ProjectileRibbon preview;
    private static Vec3 previewStep;
    private static int previewTicks;

    static void register() {
        BulletEntity.setTracerRenderer(ProjectileTrails::sample);
    }

    private static int budget() {
        if (!PhotonEffects.enabled) return 0;
        return switch (Minecraft.getInstance().options.particles().get()) {
            case ALL -> 64;
            case DECREASED -> 24;
            case MINIMAL -> 0;
        };
    }

    private static boolean sample(BulletEntity bullet, Vec3 start) {
        var level = Minecraft.getInstance().level;
        var end = bullet.position();
        var ribbon = active.get(bullet);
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
            ribbon = create(EffectProfiles.tracer(bullet.tracerItem()), level, start);
            if (ribbon == null) return false;
            active.put(bullet, ribbon);
        }
        ribbon.sample(end);
        return true;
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
        stopPreview();
        failed.clear();
    }
}
