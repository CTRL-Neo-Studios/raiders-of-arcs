package dev.ctrlneo.roa.photon;

import dev.ctrlneo.ctrlmotion.api.MarkerTimeline;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.ctrlmotion.api.SocketTransform;
import dev.ctrlneo.ctrlmotion.api.client.AnimatedSockets;
import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.renderer.GunItemRenderer;
import dev.ctrlneo.roa.photon.EffectProfiles.Visibility;
import mod.azure.azurelib.common.animation.cache.AzItemIdentity;
import mod.azure.azurelib.common.model.AzBakedModel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Matrix4fc;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Observe equipped stacks on the client. Only a world player draw supplies a usable socket. */
@EventBusSubscriber(modid = Roa.MODID, value = Dist.CLIENT)
public final class WorldEffects {
    private static final double RANGE = 48;
    private static final Map<Player, Playback> held = new IdentityHashMap<>();
    private static boolean drawingEntities;
    private static Playback drawing;

    static void register() { GunItemRenderer.setHeldItemCapture(WorldEffects::capture); }

    static void clear() {
        drawing = null;
        drawingEntities = false;
        held.values().forEach(Playback::stop);
        held.clear();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    @SubscribeEvent
    public static void stage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            var mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || !PhotonEffects.enabled()) {
                clear();
                return;
            }
            drawingEntities = true;
            drawing = null;
            var camera = event.getCamera().getPosition();
            double now = mc.player.tickCount + (double) event.getPartialTick().getGameTimeDeltaPartialTick(true);
            held.values().forEach(p -> p.present = false);
            for (var player : mc.level.players()) {
                var stack = player.getMainHandItem();
                if (stack.isEmpty() || !player.isAlive() || player.isSpectator() || player.isInvisibleTo(mc.player)
                        || player.position().distanceToSqr(camera) > RANGE * RANGE) continue;
                var item = BuiltInRegistries.ITEM.getKey(stack.getItem());
                var bindings = EffectProfiles.worldBindings(item);
                if (bindings == null) {
                    if (!ProjectileTrails.needsWorldSocket(player, item)) continue;
                    bindings = List.of();
                }
                var id = AzItemIdentity.peek(stack);
                if (id == null) continue;
                long sequence = sequence(player, stack);
                var playback = held.get(player);
                if (playback == null || !playback.matches(item, id)) {
                    if (playback != null) playback.stop();
                    // Establish a baseline on equip, reconnect and return to tracking range.
                    playback = new Playback(player, item, id, sequence, bindings);
                    held.put(player, playback);
                }
                boolean visible = player != event.getCamera().getEntity() || event.getCamera().isDetached();
                playback.begin(now, sequence, visible);
            }
            held.values().removeIf(p -> {
                if (p.present) return false;
                p.stop();
                return true;
            });
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && drawingEntities) {
            drawingEntities = false;
            drawing = null;
            for (var playback : held.values()) playback.finish(event.getCamera().getPosition());
        }
    }

    private static long sequence(Player player, ItemStack stack) {
        if (player == Minecraft.getInstance().player) {
            var view = player.getMainArm() == HumanoidArm.RIGHT
                    ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
            var owner = GunAnimationStateManager.mainView(stack, view);
            var event = owner == null ? null : owner.state().events().latest("fire");
            return event == null ? 0 : event.sequence();
        }
        // The server already synchronizes the accepted action's game tick in equipment updates.
        var state = stack.get(RoaDataComponents.GUN_STATE.get());
        return state == null ? 0 : state.lastFireTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforePlayer(RenderPlayerEvent.Pre event) {
        drawing = drawingEntities ? held.get(event.getEntity()) : null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void afterPlayer(RenderPlayerEvent.Post event) { drawing = null; }

    private static void capture(ItemStack stack, ItemDisplayContext view, RigProfile profile, AzBakedModel model, Matrix4fc pose) {
        var p = drawing;
        if (p == null || p.sockets != null || !pose.isFinite()) return;
        if (!p.active && !ProjectileTrails.needsWorldSocket(p.player, p.item)) return;
        var main = p.player.getMainArm() == HumanoidArm.RIGHT
                ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        if (view != main || !p.matches(BuiltInRegistries.ITEM.getKey(stack.getItem()), AzItemIdentity.peek(stack))) return;
        p.profile = profile;
        p.sockets = new HashMap<>();
        AnimatedSockets.sample(model, profile.rig()).forEach((name, socket) -> p.sockets.put(name, socket.inSpace(pose)));
        ProjectileTrails.worldLaunch(p.player, p.item, p.sockets);
    }

    private static final class Playback {
        final Player player;
        final ResourceLocation item;
        final UUID id;
        final PhotonEffects effects;
        final MarkerTimeline timeline = new MarkerTimeline();
        long last;
        double now, started;
        boolean present, active;
        RigProfile profile;
        Map<String, SocketTransform> sockets;

        Playback(Player player, ResourceLocation item, UUID id, long sequence, List<EffectProfiles.Binding> bindings) {
            this.player = player;
            this.item = item;
            this.id = id;
            this.last = sequence;
            effects = new PhotonEffects(item, bindings, Visibility.THIRD_PERSON);
        }

        boolean matches(ResourceLocation other, UUID stack) { return item.equals(other) && id.equals(stack); }

        void begin(double time, long sequence, boolean visible) {
            present = true;
            sockets = null;
            now = time;
            if (sequence > last) {
                last = sequence;
                active = true;
                started = now;
            }
            if (!visible && active) stop();
        }

        void stop() {
            active = false;
            sockets = null;
            effects.clear();
        }

        void finish(Vec3 camera) {
            if (!active) return;
            // A culled, stale or missing hand must never borrow a transform from a previous frame.
            if (sockets == null || !id.equals(AzItemIdentity.peek(player.getMainHandItem()))) {
                stop();
                return;
            }
            String clip = profile.layer("fire").clip();
            double age = Math.max(0, now - started);
            var head = new MarkerTimeline.Playhead("fire", clip, last, age, false, true);
            var hits = timeline.sample(profile, List.of(head));
            if (!effects.update(now, sockets, hits)) return;
            effects.anchorWorld(sockets, camera);
            var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            int before = effects.flashFrames();
            effects.submit(buffers);
            if (before != effects.flashFrames()) buffers.endLastBatch();
            if (!effects.running() && profile.markers().stream().noneMatch(m -> m.clip().equals(clip) && m.time() * 20 > age))
                active = false;
        }
    }
}
