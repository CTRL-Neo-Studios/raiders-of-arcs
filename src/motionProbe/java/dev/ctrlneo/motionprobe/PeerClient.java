package dev.ctrlneo.motionprobe;

import com.mojang.logging.LogUtils;
import dev.ctrlneo.ctrlmotion.api.ImpulseTrack;
import dev.ctrlneo.ctrlmotion.api.MarkerTimeline;
import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.ctrlmotion.api.PlaybackInstances;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.ctrlmotion.api.SocketTransform;
import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.RoaItems;
import dev.ctrlneo.roa.foundation.entity.BulletEntity;
import dev.ctrlneo.roa.foundation.RoaKeybinds;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import dev.ctrlneo.roa.foundation.client.AnimationDebug;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.renderer.FirstPersonEffects;
import dev.ctrlneo.roa.foundation.utils.GunUtils;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import mod.azure.azurelib.common.animation.cache.AzIdentifiableItemStackAnimatorCache;
import mod.azure.azurelib.common.animation.cache.AzItemIdentity;
import mod.azure.azurelib.common.animation.impl.AzItemAnimatorView;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class PeerClient {
    private static final boolean OWNER = PeerRun.ROLE.equals("Owner");
    private static final boolean PHOTON = Boolean.getBoolean("motionprobe.photon");
    private static boolean connecting, finished, ready;
    private static final Set<UUID> copies = new LinkedHashSet<>();
    private static final LinkedHashSet<Long> actions = new LinkedHashSet<>();
    private static final Set<Long> played = new LinkedHashSet<>();
    private static boolean sawSprint, sawAim, recovered, cameraChecked;
    private static boolean rejoining, sawHold, sawLowered, sawSprintArms, sawRestored;
    private static String poseError;
    private static boolean aimDuringBlend, sawEntrance, sawExit;
    private static boolean checkingCamera, sawOptic, sawBare;
    private static int frame, round;
    private static long previousStart;
    private static double previousTick;
    private static String last = "";
    private static PlaybackInstances.Instance<?> lastPlayback;
    private static int actionStarts;
    private static int shellCues;
    private static double shellStart = Double.NaN;
    private static double ventStart = Double.NaN;
    private static int bottleCues;
    private static boolean sawShell, shellExpired;
    private static int rattlerTicks;
    private static int afterBurst;
    private static boolean capturedFlash, watching;
    private static int worldTick;
    private static long observed;
    private static int lastCapture;
    private static boolean sawRattlerShell;
    private static boolean sawFlash, sawPuff, sawDebug;
    private static boolean sawCamera, sawZoom, sawImpulse, sawDetail;
    private static final long deadline = System.nanoTime() + 110_000_000_000L;

    static boolean sprinting() {
        return OWNER && ((frame >= 26 && frame <= 31) || (PHOTON && rattlerTicks >= 64 && rattlerTicks <= 82));
    }

    static void checkArms(RenderPlayerEvent.Post event) {
        var player = event.getEntity();
        if (OWNER || !player.getGameProfile().getName().equals("Owner")) return;
        var stack = player.getMainHandItem();
        if (!stack.is(RoaItems.KETTLE.get())) return;
        var state = stack.get(RoaDataComponents.GUN_STATE.get());
        var model = event.getRenderer().getModel();
        var main = player.getMainArm() == HumanoidArm.RIGHT ? model.rightArmPose : model.leftArmPose;
        boolean reload = state != null && state.isReloading();
        boolean down = player.isSprinting() || reload;
        if (main != (down ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.CROSSBOW_HOLD))
            poseError = "Unexpected arm pose " + main + " sprint=" + player.isSprinting() + " reload=" + reload;
        if (player.isSprinting()) sawSprintArms = true;
        if (reload) sawLowered = true;
        if (!down) {
            sawHold = true;
            if (sawLowered) sawRestored = true;
        }
    }

    static void camera(float pitch, float yaw, float roll) {
        var sample = GunAnimationStateManager.frame();
        if (OWNER && sample != null) {
            var rotation = sample.camera();
            if (Math.abs(rotation.pitch() - pitch) > .0001 || Math.abs(rotation.yaw() - yaw) > .0001
                    || Math.abs(rotation.roll() - roll) > .0001) poseError = "Camera pass used a different sample";
            sawCamera |= Math.abs(roll) + Math.abs(yaw) + Math.abs(pitch) > .001;
        }
        if ((watching || (worldTick > 0 && !Minecraft.getInstance().options.getCameraType().isFirstPerson()))
                && (pitch != 0 || yaw != 0 || roll != 0))
            poseError = "World visual affected camera";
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
        require(poseError == null, poseError);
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
        if (PeerRun.BENCHMARK != null) {
            if (EffectBenchmark.tick(mc)) finish(mc);
            return;
        }
        if (checkingCamera) {
            if (cameraChecked) {
                require(lastPlayback != null && lastPlayback.released(), "Playback retained after deselection");
                finish(mc);
            }
            return;
        }
        if (mc.screen != null) return;
        if (watching) {
            if (!PeerRun.read("Owner").isEmpty()) {
                require(observed == 5 && actionStarts == 0 && shellCues == 0, "Observer playback leaked or missed a shot " + observed);
                finish(mc);
            }
            return;
        }
        if (worldTick > 0) {
            switch (++worldTick) {
                case 10 -> PeerRun.signal("worldReady0", "yes");
                case 27 -> {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    mc.player.setXRot(0);
                    mc.player.setYRot(-60);
                }
                case 37 -> PeerRun.signal("worldReady1", "yes");
                case 54 -> PeerRun.signal("leaveRange", "yes");
                case 70 -> PeerRun.signal("worldReady2", "yes");
                case 86 -> PeerRun.signal("returnToRange", "yes");
                case 102 -> mc.options.setCameraType(CameraType.FIRST_PERSON);
                case 110 -> mc.player.getInventory().selected = 1;
                case 117 -> mc.player.getInventory().selected = 3;
                case 129 -> {
                    require(actionStarts == 2 && shellCues == 2, "F5 replayed hand markers");
                    mc.player.getInventory().selected = 2;
                    checkingCamera = true;
                }
            }
            return;
        }
        if (rattlerTicks > 0) {
            rattlerTicks++;
            if (PHOTON) {
                if (rattlerTicks == 3) checkEffectProfile();
                if (Boolean.getBoolean("motionprobe.capture") && rattlerTicks >= 103) mc.level.setDayTime(18000);
                switch (rattlerTicks) {
                    case 5, 107 -> {
                        mc.gui.getChat().clearMessages(false);
                        mc.getToasts().clear();
                    }
                    case 6 -> {
                        mc.player.setYRot(-72);
                        mc.player.setXRot(-12);
                    }
                    case 60 -> mc.getConnection().sendCommand("weaponfx trail");
                    case 19 -> PeerRun.signal("handTrail0", "yes");
                    case 43 -> mc.player.setXRot(-8);
                    case 48 -> PeerRun.signal("handTrail1", "yes");
                    case 10, 38, 74, 94 -> mc.getConnection().sendCommand("rattlerfx preview");
                    case 26 -> {
                        mc.player.setYRot(63);
                        mc.player.setXRot(17);
                        KeyMapping.click(RoaKeybinds.AIM_DOWN_SIGHTS.getKey());
                    }
                    case 54 -> KeyMapping.click(RoaKeybinds.AIM_DOWN_SIGHTS.getKey());
                    case 90 -> mc.getConnection().sendCommand("rattlerfx off");
                    case 106 -> mc.getConnection().sendCommand("rattlerfx on");
                    case 110 -> {
                        mc.player.setYRot(132);
                        mc.player.setXRot(-18);
                    }
                    case 120 -> PeerRun.signal("rattlerReady", "yes");
                }
            } else if (rattlerTicks == 14) PeerRun.signal("rattlerReady", "yes");
            if (sawRattlerShell) {
                require(shellCues == 2 && actionStarts == 2, "Unexpected Rattler event counts");
                if (PHOTON) {
                    afterBurst++;
                    if (afterBurst >= 47 && afterBurst <= 53)
                        mc.player.setYRot(63 - 14 * (afterBurst - 46) / 7f);
                    if (afterBurst == 66) KeyMapping.click(RoaKeybinds.AIM_DOWN_SIGHTS.getKey());
                    if (afterBurst == 118) mc.getConnection().sendCommand("rattlerfx residual");
                    if (afterBurst == 120) mc.getConnection().sendCommand("rattlerfx flash");
                    if (afterBurst == 124) mc.getConnection().sendCommand("weaponfx preview cartridge");
                    if (afterBurst < 130) return;
                    require(capturedFlash, "Missing Rattler flash");
                    mc.options.framerateLimit().set(120);
                    worldTick = 1;
                    mc.player.setXRot(0);
                    mc.player.setYRot(50);
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    return;
                }
                mc.player.getInventory().selected = 2;
                checkingCamera = true;
            }
            return;
        }
        var owner = mc.level.players().stream().filter(p -> p.getGameProfile().getName().equals("Owner"))
                .findFirst().orElse(null);
        if (frame < 245 && (owner == null || !owner.getMainHandItem().is(RoaItems.KETTLE.get()))) return;
        if (!ready) {
            // Make the full four-tick fade observable even at a low render rate.
            RoaConfig.CLIENT.actionBlendSeconds.set(.2);
            GunAnimationStateManager.onMarker(event -> {
                if (event.marker().name().equals("bottle_release")) {
                    bottleCues++;
                    if (!OWNER || event.socket().isEmpty() || !event.hit().layer().equals("reload"))
                        poseError = "Invalid bottle cue";
                    ventStart = event.frame().time().now();
                }
                if (event.marker().name().equals("shell_eject")) {
                    shellCues++;
                    if (!OWNER || event.socket().isEmpty() || !event.hit().layer().equals("fire"))
                        poseError = "Invalid shell cue";
                    shellStart = event.frame().time().now();
                }
                if (!event.marker().name().equals("action_start")) return;
                actionStarts++;
                if (!OWNER || event.frame() != GunAnimationStateManager.frame()
                        || !event.hit().layer().equals("fire") || event.socket().isEmpty()
                        || !event.source().holder().equals(mc.player.getUUID()))
                    poseError = "Marker delivered with wrong playback, frame or socket";
            });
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
                    mc.player.getInventory().selected = 3;
                    rattlerTicks = 1;
                } else if (PHOTON) {
                    mc.options.framerateLimit().set(20);
                    watching = true;
                    mc.gui.getChat().clearMessages(false);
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
        if (frame == 10 || frame == 66 || frame == 78 || frame == 89) checkPlayback(mc, owner.getMainHandItem());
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
            require(actionStarts == (OWNER ? 1 : 0), "Unexpected action marker count " + actionStarts);
            require(shellCues == (OWNER ? 1 : 0), "Unexpected shell marker count " + shellCues);
            require(OWNER ? bottleCues >= round + 1 && bottleCues <= actions.size() : bottleCues == 0,
                    "Unexpected bottle marker count " + bottleCues);
            if (OWNER) require(sawShell && shellExpired, "Missing shell spawn or cleanup");
            require(sawAim && (!OWNER || sawSprint && aimDuringBlend), "Missing sprint-to-aim blend");
            require(sawBare && sawOptic, "Missing bare or equipped stack");
            require(copies.size() == 2, "Expected two item identities: " + copies);
            require(actions.size() == 2 * (round + 1), "Missing action: " + actions);
            if (OWNER) {
                require(sawDebug, "No matching inspector capture");
                require(sawFlash && sawPuff, "Missing flash " + sawFlash + " or puff " + sawPuff);
                require(sawCamera && sawZoom, "Missing camera or FOV sample");
                require(sawImpulse && sawDetail, "Missing event impulse " + sawImpulse + " or detail " + sawDetail);
                require(played.equals(actions), "Missing first-person playback: " + played + " vs " + actions);
                if (round == 0) require(sawEntrance && sawExit, "Missing entrance or exit playback");
            } else {
                require(sawHold && sawLowered && sawRestored, "Missing third-person hold, lower or recovery");
                if (round == 1) require(sawSprintArms, "Missing lowered sprint pose");
            }
            String summary = copies + " " + actions;
            PeerRun.signal(PeerRun.ROLE + (round == 0 ? "Complete" : "Final"), summary);
        }
    }

    private static void checkPlayback(Minecraft mc, ItemStack stack) {
        var display = mc.player.getMainArm() == HumanoidArm.RIGHT
                ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        var active = GunAnimationStateManager.mainView(stack, display);
        require(GunAnimationStateManager.mainView(stack, ItemDisplayContext.GUI) == null, "GUI used held playback");
        if (!OWNER) {
            require(active == null, "Observer inherited owner's playback");
            return;
        }
        require(active != null && active.key().holder().equals(mc.player.getUUID()), "Wrong playback owner");
        require(active == GunAnimationStateManager.mainView(stack.copy(), display), "Slot sync lost playback");
        if (frame == 66) require(lastPlayback == active, "Playback restarted during action");
        if (frame == 78 || frame == 89)
            require(lastPlayback != active && lastPlayback.released(), "Selection retained previous playback");
        lastPlayback = active;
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

    // Test-only item profile. No Rattler sockets, fire layer or default event names.
    private static void checkEffectProfile() {
        var effects = new FirstPersonEffects();
        var item = new ItemStack(Items.STICK);
        var sockets = Map.of("tip", new SocketTransform(new Matrix4f().translate(0, 0, -1)));
        var impulse = new ImpulseTrack.Sample(0, 0, 0, 0);
        for (int i = 0; i < 4; i++) {
            var marker = new RigProfile.Marker("test.loop", 0, i == 1 ? "other" : "step", null);
            var hit = new MarkerTimeline.Hit(i == 0 ? "reload" : "sprint", 1, marker);
            var time = new MotionFrame.Time(i, i, 0);
            var frame = new MotionFrame<>(time, 0, MotionFrame.Rotation.ZERO, 1, impulse,
                    sockets, i == 3 ? List.of() : List.of(hit));
            effects.update(frame, item);
            require(effects.style() != null && effects.style().needsWorld() == (i == 2),
                    "Item-specific event or socket routing failed at " + i);
        }
        effects.clear();
    }

    private static boolean capturedTrail;
    private static int captured;
    private static int impactFrame;

    static void captureFrame() {
        if (PeerRun.BENCHMARK != null) {
            EffectBenchmark.frame();
            return;
        }
        if (watching || worldTick > 0) {
            var mc = Minecraft.getInstance();
            if (mc.level == null) return;
            if (PHOTON && observed == 3) {
                for (var entity : mc.level.entitiesForRendering()) {
                    if (entity instanceof BulletEntity bullet && bullet.tickCount > 0 && bullet.tickCount <= 6) {
                        screenshot(PeerRun.ROLE + "-segment-" + bullet.tickCount);
                        if (capturedTrail || bullet.tickCount < 2) continue;
                        require("roa:rattler".equals(String.valueOf(bullet.tracerItem())), "Missing source item on tracked tracer");
                        LogUtils.getLogger().info("Tracked trail at {} fps", mc.getFps());
                        screenshot(PeerRun.ROLE + "-trail");
                        capturedTrail = true;
                        break;
                    }
                }
            }
            var player = mc.level.players().stream().filter(p -> p.getGameProfile().getName().equals("Owner")).findFirst().orElse(null);
            if (player == null || !player.getMainHandItem().is(RoaItems.RATTLER.get())) return;
            var state = player.getMainHandItem().get(RoaDataComponents.GUN_STATE.get());
            if (state != null && state.lastFireTime() > observed) {
                observed = state.lastFireTime();
                if (!OWNER || observed > 2) screenshot(PeerRun.ROLE + "-world-" + observed);
            }
            return;
        }
        var sample = GunAnimationStateManager.frame();
        if (OWNER && sample != null && !finished) {
            var stack = Minecraft.getInstance().player.getMainHandItem();
            var active = GunAnimationStateManager.mainView(stack, Minecraft.getInstance().player.getMainArm() == HumanoidArm.RIGHT
                    ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND);
            var debug = AnimationDebug.selected();
            if (debug != null && debug.frame() == sample && debug.layers().size() == 6) sawDebug = true;
            if (active != null) {
                var effects = active.state().effects();
                if (effects.shellsEmitted() > 1) poseError = "Duplicate shell";
                if (effects.shellsEmitted() == 1 && sample.time().now() - shellStart >= 2.5) {
                    if (!sawShell && effects.shellCount() == 1) {
                        screenshot("first-person-shell");
                        sawShell = true;
                    }
                    if (!sawRattlerShell && stack.is(RoaItems.RATTLER.get()) && effects.shellCount() == 1) {
                        screenshot("rattler-shell");
                        sawRattlerShell = true;
                    }
                    if (sample.time().now() - shellStart > 32 && effects.shellCount() == 0) shellExpired = true;
                }
                if (PHOTON && stack.is(RoaItems.RATTLER.get())) {
                    if (Boolean.getBoolean("motionprobe.capture") && rattlerTicks >= 108
                            && afterBurst < 117 && lastCapture != rattlerTicks) {
                        lastCapture = rattlerTicks;
                        screenshot("rattler-frame-" + rattlerTicks);
                    }
                    if (!capturedFlash && effects.flashFrames() > 0) {
                        capturedFlash = true;
                        screenshot("photon-flash");
                    }
                    switch (afterBurst) {
                        case 18 -> screenshot("photon-delay");
                        case 44 -> screenshot("photon-residual");
                        case 55 -> screenshot("photon-turn");
                        case 82 -> screenshot("photon-residual-aim");
                        case 115 -> screenshot("photon-expired");
                    }
                    for (var entity : Minecraft.getInstance().level.entitiesForRendering()) {
                        if (entity instanceof BulletEntity bullet && (bullet.tickCount == 1 || bullet.tickCount == 2)) {
                            String pose = rattlerTicks < 30 ? "hip" : rattlerTicks < 70 ? "aim" : "fire";
                            screenshot("hand-trail-" + pose + "-" + bullet.tickCount);
                        }
                    }
                    if (rattlerTicks == 16) screenshot("photon-hip");
                    if (rattlerTicks == 42) {
                        if (sample.pose().aim() < .9) poseError = "Photon preview missed ADS";
                        screenshot("photon-aim");
                    }
                    if (rattlerTicks == 78) {
                        if (sample.pose().sprint() < .9) poseError = "Photon preview missed sprint";
                        screenshot("photon-sprint");
                    }
                    if (rattlerTicks == 99) screenshot("photon-off");
                    if (effects.smokeRequests() > 6 || (sawRattlerShell && effects.smokeRequests() != 6))
                        poseError = "Expected four previews and two marker puffs";
                } else if (PHOTON) {
                    if (round == 0 && sample.time().now() - ventStart >= 5 && sample.time().now() - ventStart < 9
                            && sample.pose().reload() > 0) {
                        screenshot("kettle-vent");
                        ventStart = Double.NaN;
                    }
                } else if (effects.smokeRequests() > 1) poseError = "Duplicate smoke";
                if (!sawFlash && effects.flashFrames() > 0) {
                    screenshot("first-person-flash");
                    sawFlash = true;
                }
                sawPuff |= effects.smokeRequests() > 0;
            }
            var animator = AzIdentifiableItemStackAnimatorCache.getInstance().getOrNull(stack, AzItemAnimatorView.FIRST_PERSON);
            if (!(animator instanceof GunAzItemAnimator gun) || !gun.sampledAt(sample.time())) {
                poseError = "Hand pose did not use the active frame";
                return;
            }
            if (!gun.camera(RoaConfig.CLIENT.cameraMotion.get().floatValue()).equals(sample.camera()))
                poseError = "Camera bone changed during hand pass";
            var stats = GunUtils.getEffectiveStats(stack);
            double expected = 1 + (stats.fovZoomMultiplier() - 1) * sample.pose().aim();
            if (Math.abs(expected - sample.fovScale()) > .00001) poseError = "Pose and zoom differ";
            sawZoom |= sample.fovScale() < .99;
            sawImpulse |= sample.impulse().itemPitch() != 0 && sample.impulse().cameraPitch() != 0;
            sawDetail |= !gun.getAnimationControllerContainer().getOrNull("fire_controller").stateMachine().isStopped();
        }
        if (finished || frame == captured || round != 0) return;
        if (OWNER && PHOTON && frame >= 145 && frame < 195) {
            if (impactFrame == 0 && !PeerRun.read("impactsSent").isEmpty()) impactFrame = frame;
            if (impactFrame > 0) {
                int age = frame - impactFrame;
                if (age == 2 || age == 4 || age == 6 || age == 9 || age == 21) {
                    screenshot("impact-" + age);
                    captured = frame;
                }
            }
        }
        String name = OWNER ? switch (frame) {
            case 36 -> "aim-front";
            case 39 -> "aim-right";
            case 41 -> "aim-left";
            default -> null;
        } : switch (frame) {
            case 17 -> "hold";
            case 116 -> "lowered";
            default -> null;
        };
        if (name == null) return;
        captured = frame;
        screenshot(name);
    }

    private static void screenshot(String name) {
        try (var image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            image.writeToFile(Path.of(System.getProperty("motionprobe.dir"), name + ".png"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static long frozenFrame;

    private static void drive(Minecraft mc) {
        if (round == 0) {
            var connection = mc.getConnection();
            switch (frame) {
                case 10, 94 -> {
                    mc.gui.getChat().clearMessages(false);
                    mc.getToasts().clear();
                }
                case 12 -> PeerRun.signal("effectsReady", "yes");
                case 24 -> connection.sendCommand("ctrlmotion layers");
                case 29 -> connection.sendCommand("ctrlmotion off");
                case 30 -> {
                    if (PHOTON) connection.sendCommand("weaponfx trail");
                }
                case 122 -> connection.sendCommand("ctrlmotion sockets");
                case 145 -> {
                    if (PHOTON) {
                        mc.gui.getChat().clearMessages(false);
                        mc.player.setXRot(14);
                        PeerRun.signal("impactWall", "yes");
                    }
                }
                case 180 -> {
                    if (PHOTON) mc.player.setXRot(0);
                }
                case 186 -> {
                    if (PHOTON) {
                        mc.options.particles().set(net.minecraft.client.ParticleStatus.MINIMAL);
                        connection.sendCommand("weaponfx impact");
                    }
                }
                case 190 -> {
                    if (PHOTON) mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
                }
                case 126 -> {
                    connection.sendCommand("ctrlmotion freeze");
                    frozenFrame = AnimationDebug.selected().frame().time().frame();
                }
                case 130 -> {
                    require(AnimationDebug.selected().frame().time().frame() == frozenFrame, "Inspector failed to freeze");
                    connection.sendCommand("ctrlmotion back");
                    require(AnimationDebug.selected().frame().time().frame() < frozenFrame, "Inspector failed to step");
                    connection.sendCommand("ctrlmotion next");
                    require(AnimationDebug.selected().frame().time().frame() == frozenFrame, "Inspector lost frame");
                    connection.sendCommand("ctrlmotion dump");
                    connection.sendCommand("ctrlmotion live");
                }
                case 135 -> {
                    require(AnimationDebug.selected().frame().time().frame() > frozenFrame, "Inspector failed to resume");
                    connection.sendCommand("ctrlmotion off");
                    require(AnimationDebug.selected() == null, "Stale inspector");
                }
            }
        }
        if (round == 0 && (frame == 37 || frame == 40 || frame == 42)) {
            mc.player.setYRot(frame == 37 ? 105 : frame == 40 ? -86 : 0);
            mc.player.setXRot(frame == 37 ? 32 : frame == 40 ? -33 : 0);
        }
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
        boolean aiming = OWNER ? GunAnimationStateManager.isPlayerAiming() : stack.has(RoaDataComponents.AIMING.get());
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
            if (OWNER && "weapon.reload".equals(action) && controller.sampleTick() > 0) {
                double tick = controller.sampleTick();
                if (previousStart == start) require(tick + 1 >= previousTick, "Duplicate start " + start);
                previousStart = start;
                previousTick = tick;
                if (played.add(start)) {
                    LogUtils.getLogger().info("Motion {} first sample {} for {} at {}", PeerRun.ROLE, tick, id, start);

                }
            }
        }
        if (!OWNER && animator != null) {
            for (var layer : animator.getAnimationControllerContainer().getAll()) {
                require(layer.stateMachine().isStopped(), "Active third-person animation " + layer.currentAnimation());
            }
        }
        // Observation is driven by synchronized state, even when no animator has run.
        if (actions.size() == 2 * (round + 1) && state != null && !state.isReloading()
                && state.reloadStartTime() > actions.getLast()
                && gameTime - state.reloadStartTime() >= RoaConfig.CLIENT.actionBlendSeconds.get() * 20 + 2) {
            require(!aiming, "Stale aim");
            if (OWNER) {
                require(animator instanceof GunAzItemAnimator gun && gun.reloadWeight() == 0
                        && "stopped".equals(action), "Held action " + action);
                require(GunAnimationStateManager.aimWeight(1) == 0, "Stale aim blend");
            }
            recovered = true;
        }
        String sample = id + " aim=" + aiming
                + " state=" + (state == null ? -1 : state.isReloading() ? state.reloadStartTime() : 0) + " action=" + action;
        if (!last.equals(sample)) LogUtils.getLogger().info("Motion {} round {} tick {} {}", PeerRun.ROLE, round, frame, sample);
        last = sample;
    }
}
