package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.MarkerBus;
import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.ctrlmotion.api.PlaybackInstances;
import dev.ctrlneo.ctrlmotion.api.PlaybackInstances.Hand;
import dev.ctrlneo.ctrlmotion.api.PlaybackInstances.Instance;
import dev.ctrlneo.ctrlmotion.api.PlaybackInstances.Key;
import dev.ctrlneo.roa.foundation.items.GunItem;
import mod.azure.azurelib.AzureLib;
import mod.azure.azurelib.common.animation.cache.AzIdentifiableItemStackAnimatorCache;
import mod.azure.azurelib.common.animation.cache.AzItemIdentity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;
import java.util.function.Consumer;

/** Only the local first-person hands play clips. World and inventory passes never acquire playback. */
public final class GunAnimationStateManager {
    static final MarkerBus<Key, GunPlayback.Pose> markers = new MarkerBus<>();

    /** Local main-hand cues, delivered after the frame has been committed on the render thread. */
    public static MarkerBus.Subscription onMarker(Consumer<MarkerBus.Event<Key, GunPlayback.Pose>> listener) {
        return markers.subscribe(listener);
    }

    private static final PlaybackInstances<GunPlayback> sessions = new PlaybackInstances<>((key, state) -> {
        state.release();
        discardAnimator(state.viewAlias == null ? key.item() : state.viewAlias);
    });
    private static LocalPlayer owner;
    private static Instance<GunPlayback> main, off;
    private static int slot;

    private GunAnimationStateManager() {}

    private static void discardAnimator(UUID id) {
        AzIdentifiableItemStackAnimatorCache.getInstance().remove(id);
    }

    /** Called once before input. A new stack in the same slot is a new selection. */
    static boolean sync(LocalPlayer player) {
        if (player != owner) {
            clear();
            owner = player;
        }
        var previous = main;
        int selected = player.getInventory().selected;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        main = bind(main, player.getMainHandItem(), Hand.MAIN, right, selected != slot);
        off = bind(off, player.getOffhandItem(), Hand.OFF, !right, false);
        slot = selected;
        if (off != null) {
            boolean duplicate = main != null && main.key().item().equals(off.key().item());
            if (duplicate && off.state().viewAlias == null) {
                if (main != previous) discardAnimator(off.key().item());
                off.state().viewAlias = UUID.randomUUID();
            } else if (!duplicate && off.state().viewAlias != null) {
                discardAnimator(off.state().viewAlias);
                off.state().viewAlias = null;
            }
        }
        if (main != previous) AnimationDebug.reset();
        if (main != previous && previous != null) {
            RecoilManager.releaseItem();
            ItemCameraMotion.reset();
        }
        if (main != previous && main != null)
            main.state().events().submit("draw", main.id(), player.tickCount, null);
        return main != previous;
    }

    private static Instance<GunPlayback> bind(Instance<GunPlayback> previous, ItemStack stack,
                                               Hand hand, boolean right, boolean changedSlot) {
        if (!(stack.getItem() instanceof GunItem)) {
            if (previous != null) sessions.release(previous);
            return null;
        }
        var view = right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        var rig = BuiltInRegistries.ITEM.getKey(stack.getItem());
        UUID id = AzItemIdentity.resolve(stack);
        boolean persistent = AzItemIdentity.hasPersistentId(stack);
        if (previous != null) {
            var key = previous.key();
            if (!changedSlot && key.rig().equals(rig) && key.view() == view) {
                if (id.equals(key.item())) return previous;
                // The initial inventory sync assigns an identity after the first local draw.
                if (!previous.state().persistent && persistent) {
                    sessions.identify(previous, id);
                    discardAnimator(key.item());
                    previous.state().persistent = true;
                    return previous;
                }
            }
            sessions.release(previous);
        }
        var key = new Key(rig, owner.getUUID(), id, hand, view);
        return sessions.acquire(key, () -> new GunPlayback(persistent));
    }

    // AzureLib has one FIRST_PERSON cache slot per UUID. An exact duplicate in the other hand
    // needs a private renderer key. Never write to the inventory or change the server dispatch ID.
    public static ItemStack renderStack(ItemStack stack, ItemDisplayContext view) {
        if (off == null || off.state().viewAlias == null || !matches(off, stack, view)) return stack;
        var copy = stack.copy();
        copy.set(AzureLib.AZ_ID.get(), off.state().viewAlias);
        return copy;
    }

    private static boolean matches(Instance<GunPlayback> instance, ItemStack stack, ItemDisplayContext view) {
        return instance != null && instance.key().view() == view && !stack.isEmpty()
                && instance.key().item().equals(AzItemIdentity.resolve(stack))
                && instance.key().rig().equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    /** Ignore an earlier hand render while vanilla is finishing a slot switch. */
    public static Instance<GunPlayback> mainView(ItemStack stack, ItemDisplayContext view) {
        return matches(main, stack, view) && current() != null ? main : null;
    }

    static GunPlayback current() {
        if (main == null || owner != Minecraft.getInstance().player || slot != owner.getInventory().selected
                || !matches(main, owner.getMainHandItem(), main.key().view())) return null;
        return main.state();
    }

    static Instance<GunPlayback> selected() {
        return main;
    }

    public static MotionFrame<GunPlayback.Pose> frame() {
        var active = current();
        return active == null ? null : active.frame();
    }

    public static void acceptedShot(UUID stack, long sequence, float pitch, float yaw) {
        var active = current();
        if (active == null || !main.key().item().equals(stack)) return;
        double now = (double) owner.tickCount + Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        active.events().submit("fire", sequence, now, new GunPlayback.Kick(pitch, yaw));
    }

    public static boolean isPlayerAiming() {
        var state = current();
        return state != null && state.aiming;
    }

    public static float aimWeight(float fraction) {
        var state = current();
        return state == null ? 0 : state.aimWeight(fraction);
    }

    public static float sprintWeight(float fraction) {
        var state = current();
        return state == null ? 0 : state.sprintWeight(fraction);
    }

    static void clear() {
        AnimationDebug.disable();
        sessions.clear();
        owner = null;
        main = off = null;
        ItemCameraMotion.reset();
        RecoilManager.reset();
    }
}
