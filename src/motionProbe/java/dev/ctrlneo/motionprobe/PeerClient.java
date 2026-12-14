package dev.ctrlneo.motionprobe;

import com.mojang.logging.LogUtils;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.RoaItems;
import dev.ctrlneo.roa.foundation.RoaKeybinds;
import dev.ctrlneo.roa.foundation.client.AdsStateManager;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import mod.azure.azurelib.common.animation.cache.AzIdentifiableItemStackAnimatorCache;
import mod.azure.azurelib.common.animation.cache.AzItemIdentity;
import mod.azure.azurelib.common.animation.impl.AzItemAnimatorView;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class PeerClient {
    private static final boolean OWNER = PeerRun.ROLE.equals("Owner");
    private static boolean connecting, finished, ready;
    private static final Set<UUID> copies = new LinkedHashSet<>();
    private static final Set<Long> actions = new LinkedHashSet<>();
    private static final Set<Long> played = new LinkedHashSet<>();
    private static boolean rejoining, sawSprint, sawAim, recovered, cameraChecked;
    private static boolean aimDuringBlend, sawEntrance, sawExit;
    private static boolean checkingCamera, sawOptic, sawBare;
    private static int frame, round;
    private static long previousStart;
    private static double previousTick;
    private static String last = "";
    private static final long deadline = System.nanoTime() + 110_000_000_000L;

    static boolean sprinting() {
        return OWNER && frame >= 26 && frame <= 31;
    }

    static void camera(float pitch, float yaw, float roll) {
        if (!checkingCamera || cameraChecked) return;
        require(pitch == 0 && yaw == 0 && roll == 0, "Camera offset remained after deselection");
        cameraChecked = true;
    }

    static void tick(Minecraft mc) {
        try {
            update(mc);
        } catch (RuntimeException | AssertionError failure) {
            PeerRun.signal("failed", PeerRun.ROLE + " at tick " + frame + ": " + failure);
            LogUtils.getLogger().error("Motion probe failed", failure);
            finished = true;
            mc.stop();
        }
    }

    private static void update(Minecraft mc) {
        if (finished) return;
        if (!PeerRun.read("failed").isEmpty()) {
            finished = true;
            mc.stop();
            return;
        }
        if (mc.screen instanceof DisconnectedScreen || System.nanoTime() > deadline) {
            finished = true;
            PeerRun.signal("failed", PeerRun.ROLE + " at tick " + frame);
            mc.stop();
            return;
        }
        mc.options.pauseOnLostFocus = false;
        if (mc.player == null || mc.level == null) {
            String port = PeerRun.read("port");
            if (connecting || port.isEmpty() || (rejoining && PeerRun.read("rejoin").isEmpty())) return;
            connecting = true;
            var address = "127.0.0.1:" + Integer.parseInt(port);
            ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                    new ServerData("Motion test", address, ServerData.Type.OTHER), false, null);
            return;
        }
        if (checkingCamera) {
            if (cameraChecked) finish(mc);
            return;
        }
        if (mc.screen != null) return;
        var owner = mc.level.players().stream().filter(p -> p.getGameProfile().getName().equals("Owner"))
                .findFirst().orElse(null);
        if (frame < 245 && (owner == null || !owner.getMainHandItem().is(RoaItems.KETTLE.get()))) return;
        if (!ready) {
            // Make the full four-tick fade observable even at a low render rate.
            RoaConfig.CLIENT.actionBlendSeconds.set(.2);
            ready = true;
            PeerRun.signal(PeerRun.ROLE + "Ready", "yes");
        }
        if (PeerRun.read("OwnerReady").isEmpty() || PeerRun.read("ObserverReady").isEmpty()) return;
        if (frame == 245) {
            String phase = round == 0 ? "Complete" : "Final";
            String other = PeerRun.read((OWNER ? "Observer" : "Owner") + phase);
            if (other.isEmpty()) return;
            require(other.equals(copies + " " + actions), "Peer saw different identities or starts: " + other);
            if (round == 1) {
                if (OWNER) {
                    mc.player.getInventory().selected = 2;
                    checkingCamera = true;
                } else finish(mc);
                return;
            }
            frame = 0;
            round++;
            sawAim = sawSprint = aimDuringBlend = recovered = false;
            if (!OWNER) addDelay(mc);
            if (OWNER) mc.player.getInventory().selected = 1;
        }
        if (frame == 0 && round == 1 && OWNER && PeerRun.read("delay").isEmpty()) return;
        if (frame == 90 && round == 1 && OWNER && PeerRun.read("detached").isEmpty()) return;
        frame++;
        trace(owner.getMainHandItem(), mc.level.getGameTime());
        if (OWNER) drive(mc);
        if (round == 1 && !OWNER && frame == 90) {
            rejoining = true;
            connecting = false;
            mc.level.disconnect();
            mc.disconnect(new TitleScreen());
            PeerRun.signal("detached", "yes");
        }
        // A slow server or a client that joined early can still be inside the action.
        // Keep sampling until the synchronized exit has elapsed (bounded by the run deadline).
        if (frame == 245 && !recovered) {
            frame--;
            return;
        }
        if (frame == 245) {
            require(sawAim && (!OWNER || sawSprint && aimDuringBlend), "Missing sprint-to-aim blend");
            require(sawBare && sawOptic, "Missing bare or equipped stack");
            require(copies.size() == 2, "Expected two item identities: " + copies);
            require(actions.size() == 2 * (round + 1), "Missing action: " + actions);
            require(played.equals(actions), "Missing main playback: " + played + " vs " + actions);
            if (round == 0) require(sawEntrance && sawExit, "Missing normal entrance or exit playback");
            String summary = copies + " " + actions;
            PeerRun.signal(PeerRun.ROLE + (round == 0 ? "Complete" : "Final"), summary);
        }
    }

    private static void finish(Minecraft mc) {
        finished = true;
        MotionProbe.passed();
        PeerRun.signal(PeerRun.ROLE, "done");
        mc.stop();
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    /** Delay incoming play updates on this isolated observer by three nominal ticks. */
    private static void addDelay(Minecraft mc) {
        var channel = mc.getConnection().getConnection().channel();
        channel.pipeline().addBefore("packet_handler", "motion_test_delay", new ChannelInboundHandlerAdapter() {
            @Override public void channelRead(ChannelHandlerContext ctx, Object message) {
                ctx.executor().schedule(() -> ctx.fireChannelRead(message), 150, TimeUnit.MILLISECONDS);
            }
        });
        PeerRun.signal("delay", "150");
    }

    private static void drive(Minecraft mc) {
        switch (frame) {
            case 1 -> RoaConfig.CLIENT.toggleAds.set(true);
            case 20, 21, 23, 25, 31, 42, 59 -> KeyMapping.click(RoaKeybinds.AIM_DOWN_SIGHTS.getKey());
            case 50, 94 -> KeyMapping.click(RoaKeybinds.RELOAD.getKey());
            case 69 -> mc.player.getInventory().selected = 1 - round;
            case 81 -> mc.player.getInventory().selected = round;
        }
    }

    private static void trace(ItemStack stack, long gameTime) {
        UUID id = AzItemIdentity.peek(stack);
        var state = stack.get(RoaDataComponents.GUN_STATE.get());
        var parts = stack.get(RoaDataComponents.GUN_ATTACHMENTS.get());
        if (parts != null) {
            if (parts.optic().isEmpty()) sawBare = true;
            else {
                require(ServerCheck.OPTIC.equals(parts.optic().get(RoaDataComponents.AIM_SOCKET.get())),
                        "Lost optic binding during stack synchronization");
                sawOptic = true;
            }
        }
        var view = OWNER ? AzItemAnimatorView.FIRST_PERSON : AzItemAnimatorView.DEFAULT;
        var animator = id == null ? null : AzIdentifiableItemStackAnimatorCache.getInstance().getOrNull(id, view);
        var controller = animator == null ? null : animator.getAnimationControllerContainer().getOrNull("reload");
        String action = controller == null ? "missing" : controller.stateMachine().isStopped() ? "stopped"
                : controller.currentAnimation() == null ? "pending" : controller.currentAnimation().animation().name();
        boolean aiming = OWNER ? AdsStateManager.isPlayerAiming() : stack.has(RoaDataComponents.AIMING.get());
        if ("weapon.reload".equals(action) && controller.weight() > 0 && controller.weight() < 1) {
            sawEntrance |= controller.sampleTick() < .01;
            sawExit |= controller.sampleTick() >= controller.currentAnimation().animation().length() - .01;
        }
        sawAim |= aiming;
        sawSprint |= GunAnimationStateManager.sprintWeight(1) > .5f;
        aimDuringBlend |= aiming && GunAnimationStateManager.sprintWeight(1) > .01f;
        if (id != null) copies.add(id);
        if (state != null && state.isReloading()) {
            require(!aiming, "Aim accepted during reload");
            long start = state.reloadStartTime();
            actions.add(start);
            if ("weapon.reload".equals(action) && controller.sampleTick() > 0) {
                double tick = controller.sampleTick();
                if (previousStart == start) require(tick + 1 >= previousTick, "Duplicate start " + start);
                previousStart = start;
                previousTick = tick;
                if (played.add(start)) {
                    LogUtils.getLogger().info("Motion {} first sample {} for {} at {}", PeerRun.ROLE, tick, id, start);
                    if (rejoining) require(tick >= 10, "Rejoined action restarted from frame zero");
                }
            }
        }
        // Check two ticks past the procedural fade so the renderer has sampled the new state.
        if (played.size() == 2 * (round + 1) && state != null && !state.isReloading()
                && state.reloadStartTime() > previousStart
                && gameTime - state.reloadStartTime() >= RoaConfig.CLIENT.actionBlendSeconds.get() * 20 + 2
                && animator instanceof GunAzItemAnimator gun) {
            require(!aiming && gun.reloadWeight() == 0 && "stopped".equals(action), "Held action " + action);
            require(AdsStateManager.weight(1) == 0, "Stale aim");
            recovered = true;
        }
        String sample = id + " aim=" + aiming
                + " state=" + (state == null ? -1 : state.isReloading() ? state.reloadStartTime() : 0) + " action=" + action;
        if (!last.equals(sample)) LogUtils.getLogger().info("Motion {} round {} tick {} {}", PeerRun.ROLE, round, frame, sample);
        last = sample;
    }
}
