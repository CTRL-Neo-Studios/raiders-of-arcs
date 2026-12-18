package dev.ctrlneo.motionprobe;

import com.mojang.logging.LogUtils;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.RoaItems;
import dev.ctrlneo.roa.foundation.RoaPackets;
import dev.ctrlneo.roa.foundation.entity.BulletEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.ctrlneo.roa.foundation.network.packets.ShotMotionPacket;
import mod.azure.azurelib.common.animation.cache.AzItemIdentity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Optional;
import java.util.concurrent.locks.LockSupport;

/** The stock GameTest player list has one slot. Use two disposable, unsaved test players. */
final class PeerHost {
    private final GameTestHelper test;
    private final MinecraftServer server;
    private final BlockPos origin;
    private ServerPlayer owner, observer;
    private long nextTick;
    private long start;
    private int starts;
    private boolean sentMotion;
    private boolean sentRattler;
    private int worldShots, handTrails;
    private boolean distant, returned;
    private boolean impactsStarted;

    PeerHost(GameTestHelper test) {
        this.test = test;
        server = test.getLevel().getServer();
        origin = test.absolutePos(new BlockPos(0, 12, 0));
    }

    void start() {
        var players = new PlayerList(server, server.registries(), null, 2) {
            @Override public Optional<CompoundTag> load(ServerPlayer player) { return Optional.empty(); }
            @Override protected void save(ServerPlayer player) {}
        };
        server.setPlayerList(players);
        players.setViewDistance(3);
        players.setSimulationDistance(3);
        for (int x = -5; x <= 5; x++) {
            for (int z = -6; z <= 6; z++) {
                test.getLevel().setBlockAndUpdate(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState());
            }
        }
        try {
            var loopback = InetAddress.getByName("127.0.0.1");
            int port;
            try (var socket = new ServerSocket(0, 2, loopback)) {
                port = socket.getLocalPort();
            }
            server.getConnection().startTcpServerListener(loopback, port);
            PeerRun.signal("port", String.valueOf(port));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        test.onEachTick(this::tick);
    }

    private void sendVisual(ItemStack stack, long sequence) {
        // Match the two production signals. No projectile or inventory consumption in this test.
        var key = RoaDataComponents.GUN_STATE.get();
        stack.set(key, stack.get(key).fired(sequence));
        var packet = new ShotMotionPacket(AzItemIdentity.peek(stack), sequence, .4f, .2f);
        RoaPackets.sendToPlayer(owner, packet);
        RoaPackets.sendToPlayer(owner, packet);
    }

    private BulletEntity visualTracer(ItemStack stack, boolean slow) {
        var tracer = new BulletEntity(test.getLevel(), owner, 0, 88, 0, true);
        tracer.setTracerItem(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        var forward = owner.getLookAngle();
        tracer.setPos(owner.getEyePosition().add(forward.scale(.5)));
        if (slow) tracer.setDeltaMovement(forward.scale(.6));
        else tracer.shoot(forward, 0);
        test.getLevel().addFreshEntity(tracer);
        // End the fast fixtures before they can leave tracking and reappear during the range test.
        if (!slow) test.runAfterDelay(4, tracer::discard);
        return tracer;
    }

    private final long[] completionTicks = new long[2];

    private void impactWall() {
        var wall = java.util.List.of(Blocks.GLASS, Blocks.OAK_PLANKS, Blocks.IRON_BLOCK, Blocks.STONE, Blocks.WHITE_WOOL);
        for (int i = 0; i < wall.size(); i++)
            test.getLevel().setBlockAndUpdate(origin.offset(i - 2, 1, 0), wall.get(i).defaultBlockState());
        test.getLevel().setBlockAndUpdate(origin.offset(0, 3, 0), Blocks.DIRT.defaultBlockState());
        // Give both clients the block updates before sending the contact events.
        test.runAfterDelay(7, () -> {
            for (int i = -2; i <= 2; i++) impact(origin.offset(i, 1, 0), Direction.NORTH);
            impact(origin.offset(0, 3, 0), Direction.DOWN);
            impact(origin.offset(0, -1, 0), Direction.UP);
            PeerRun.signal("impactsSent", "yes");
        });
        test.runAfterDelay(58, () -> {
            for (int i = -2; i <= 2; i++) test.getLevel().removeBlock(origin.offset(i, 1, 0), false);
            test.getLevel().removeBlock(origin.offset(0, 3, 0), false);
        });
    }

    private void impact(BlockPos pos, Direction face) {
        var normal = Vec3.atLowerCornerOf(face.getNormal());
        var visual = new BulletEntity(test.getLevel(), owner, 0, 8, 0, false) {
            @Override protected void onHitBlock(BlockHitResult hit) {
                super.onHitBlock(hit);
                super.onHitBlock(hit); // Duplicate delivery must not double the burst.
            }
        };
        visual.setTracerItem(BuiltInRegistries.ITEM.getKey(RoaItems.KETTLE.get()));
        visual.setPos(pos.getCenter().add(normal.scale(.85)));
        visual.setDeltaMovement(normal.scale(-.6));
        test.getLevel().addFreshEntity(visual);
    }

    private int benchmarkTick;
    private int benchmarkWeapon;

    private void benchmark() {
        if (!PeerRun.read("Owner").isEmpty() && !PeerRun.read("Observer").isEmpty()) {
            MotionProbe.passed();
            test.succeed();
            return;
        }
        if (owner == null || observer == null) return;
        if (benchmarkTick == 0) {
            if (PeerRun.read("readyOwner").isEmpty() || PeerRun.read("readyObserver").isEmpty()) return;
            PeerRun.signal("burst", "start");
        }
        int t = benchmarkTick++;
        // Two simultaneous streams. Both clients receive the same impacts and tracked tracers.
        if ((t < 6 || (t >= 30 && t < 190)) && t % 2 == 0) {
            for (var player : java.util.List.of(owner, observer)) {
                var stack = player.getMainHandItem();
                var key = RoaDataComponents.GUN_STATE.get();
                stack.set(key, stack.get(key).fired(t + 1));
                RoaPackets.sendToPlayer(player, new ShotMotionPacket(AzItemIdentity.peek(stack), t + 1, .4f, .2f));
            }
            visualTracer(owner.getMainHandItem(), false);
            int cell = t / 2 % 48;
            impact(origin.offset(cell % 8 - 4, -1, cell / 8 - 3), Direction.UP);
        }
        // After timing, exercise both clients' reloaded profiles, including Ferro.
        if (t == 190) PeerRun.signal("reload", "now");
        if (benchmarkWeapon < 3 && !PeerRun.read("fireOwner" + benchmarkWeapon).isEmpty()
                && !PeerRun.read("fireObserver" + benchmarkWeapon).isEmpty()) {
            for (var player : java.util.List.of(owner, observer))
                RoaPackets.sendToPlayer(player, new ShotMotionPacket(AzItemIdentity.peek(player.getMainHandItem()), t, .4f, .2f));
            benchmarkWeapon++;
        }
    }

    private void tick() {
        // GameTestServer normally sprints through ticks. Match the real clients'
        // 20 Hz clock, without accumulating catch-up work after a slow frame.
        // Chunk loading and player joins can unpark the server thread early.
        long remaining;
        while ((remaining = nextTick - System.nanoTime()) > 0 && !Thread.currentThread().isInterrupted()) {
            LockSupport.parkNanos(remaining);
        }
        nextTick = System.nanoTime() + 50_000_000L;
        if (!PeerRun.read("failed").isEmpty()) {
            test.fail("Client failed: " + PeerRun.read("failed"));
            return;
        }
        for (var player : server.getPlayerList().getPlayers()) {
            boolean local = player.getGameProfile().getName().equals("Owner");
            if (local ? player == owner : player == observer) continue;
            player.teleportTo(test.getLevel(), origin.getX() + .5, origin.getY(), origin.getZ() + (local ? -2 : 2),
                    local ? 0 : 180, 0);
            if (PeerRun.BENCHMARK != null) {
                if (local) owner = player;
                else observer = player;
                int slot = 0;
                for (var gun : java.util.List.of(RoaItems.RATTLER.get(), RoaItems.KETTLE.get(), RoaItems.FERRO.get())) {
                    var stack = gun.getDefaultInstance();
                    AzItemIdentity.getOrCreate(stack);
                    player.getInventory().setItem(slot++, stack);
                }
                continue;
            }
            if (local) {
                owner = player;
                for (int i = 0; i < 2; i++) {
                    var stack = RoaItems.KETTLE.get().getDefaultInstance();
                    if (i == 1) stack.set(RoaDataComponents.GUN_ATTACHMENTS.get(), ServerCheck.attachments());
                    AzItemIdentity.getOrCreate(stack);
                    owner.getInventory().setItem(i, stack);
                }
                var rattler = RoaItems.RATTLER.get().getDefaultInstance();
                AzItemIdentity.getOrCreate(rattler);
                owner.getInventory().setItem(3, rattler);
                owner.getInventory().setItem(8, new ItemStack(RoaItems.LIGHT_AMMO.get(), 60));
            } else {
                observer = player;
            }
        }
        if (PeerRun.BENCHMARK != null) {
            benchmark();
            return;
        }
        if (owner != null) {
            if (!impactsStarted && !PeerRun.read("impactWall").isEmpty()) {
                impactsStarted = true;
                impactWall();
            }
            var stack = owner.getMainHandItem();
            // Exercise the real payload without a gameplay action or changing inventory.
            if (!sentMotion && !PeerRun.read("effectsReady").isEmpty()) {
                var key = RoaDataComponents.GUN_STATE.get();
                stack.set(key, stack.get(key).fired(1));
                var shot = new ShotMotionPacket(AzItemIdentity.peek(stack), 1, .75f, -.25f);
                RoaPackets.sendToPlayer(owner, shot);
                RoaPackets.sendToPlayer(owner, shot);
                sentMotion = true;
            }
            if (stack.is(RoaItems.RATTLER.get()) && handTrails < 2
                    && !PeerRun.read("handTrail" + handTrails).isEmpty()) {
                visualTracer(stack, false);
                handTrails++;
            }
            if (!sentRattler && stack.is(RoaItems.RATTLER.get()) && !PeerRun.read("rattlerReady").isEmpty()) {
                if (handTrails == 2) visualTracer(stack, false);
                sendVisual(stack, 2);
                sentRattler = true;
            }
            if (sentRattler && !distant && !PeerRun.read("leaveRange").isEmpty()) {
                distant = true;
                var far = origin.offset(35, 0, 33);
                test.getLevel().setBlockAndUpdate(far.below(), Blocks.STONE.defaultBlockState());
                observer.teleportTo(test.getLevel(), far.getX() + .5, far.getY(), far.getZ() + .5, 135, 0);
            }
            if (distant && !returned && !PeerRun.read("returnToRange").isEmpty()) {
                returned = true;
                observer.teleportTo(test.getLevel(), origin.getX() + .5, origin.getY(), origin.getZ() + 2, 180, 0);
            }
            if (sentRattler && worldShots < 3 && stack.is(RoaItems.RATTLER.get())
                    && !PeerRun.read("worldReady" + worldShots).isEmpty()) {
                if (worldShots == 2) test.assertTrue(owner.distanceTo(observer) > 48, "Observer did not leave range");
                if (worldShots == 0) {
                    var tracer = visualTracer(stack, true);
                    test.runAfterDelay(11, () -> tracer.teleportTo(origin.getX() + 23, origin.getY() + 6, origin.getZ()));
                }
                sendVisual(stack, 3 + worldShots++);
            }
            var state = stack.get(RoaDataComponents.GUN_STATE.get());
            if (state != null && state.isReloading() && start != state.reloadStartTime()) {
                start = state.reloadStartTime();
                starts++;
                if (starts == 2 || starts == 4) {
                    var timing = stack.get(RoaDataComponents.GUN_RELOAD.get());
                    completionTicks[starts / 2 - 1] = start + timing.getReloadDurationTicks();
                }
                LogUtils.getLogger().info("Motion server action {} stack {} start {}",
                        starts, AzItemIdentity.peek(stack), start);
            }
            if (starts == 4 && test.getLevel().getGameTime() == start + 15)
                PeerRun.signal("rejoin", "yes");
        }
        if (!PeerRun.read("Owner").isEmpty() && !PeerRun.read("Observer").isEmpty()) {
            test.assertTrue(starts == 4, "Server started " + starts + " actions instead of 4");
            for (int i = 0; i < 2; ++i) {
                var stack = owner.getInventory().getItem(i);
                var state = stack.get(RoaDataComponents.GUN_STATE.get());
                test.assertTrue(state != null && !state.isReloading() && state.reloadStartTime() == completionTicks[i]
                                && !stack.has(RoaDataComponents.AIMING.get()),
                        "Stale server state in slot " + i);
            }
            MotionProbe.passed();
            test.succeed();
        }
    }
}
