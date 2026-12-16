package dev.ctrlneo.roa.foundation.client.renderer;

import net.minecraft.world.phys.Vec3;

/** Headless checks for cosmetic simulation. A frame may advance zero, one or many fixed steps. */
public final class ShellCheck {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 START = new Vec3(.1, .6, -.5);
    private static final Vec3 DIRECTION = new Vec3(1, 1, -.25);
    private static final Shells.Collision FLOOR = (a, b) -> b.y > 0 ? null :
            new Shells.Contact(a.lerp(b, a.y / (a.y - b.y)), UP);

    public static void run() {
        var slow = new Shells();
        var fast = new Shells();
        for (var pool : new Shells[]{slow, fast}) {
            pool.spawn(START, DIRECTION, 0, 1, Shells.LIMIT);
            pool.spawn(START, DIRECTION, 0, 1, Shells.LIMIT);
            pool.spawn(START, DIRECTION, 0, 0, Shells.LIMIT);
            if (pool.emittedCount() != 1) throw new AssertionError("Replayed cue");
        }
        var a = slow.active.getFirst();
        var b = fast.active.getFirst();
        boolean falling = false, bounced = false;
        double last = START.y;
        for (int i = 0; i <= 120; i++) {
            double now = i * .25;
            fast.advance(now, Vec3.ZERO, FLOOR, Shells.LIMIT);
            if (i % 5 != 0) continue;
            slow.advance(now, Vec3.ZERO, FLOOR, Shells.LIMIT);
            slow.advance(now, Vec3.ZERO, FLOOR, Shells.LIMIT);
            var p = a.position(now);
            if (p.distanceTo(b.position(now)) > 1e-7 || a.tumble(now) != b.tumble(now))
                throw new AssertionError("Frame-dependent shell motion");
            if (p.y < 0) throw new AssertionError("Fell through floor");
            if (i == 5 && (p.x <= START.x || p.y <= START.y || a.tumble(now) == 0))
                throw new AssertionError("Shell failed to leave animated pivot");
            if (p.y < last) falling = true;
            if (falling && p.y > last) bounced = true;
            last = p.y;
        }
        if (!bounced || Math.abs(last - Shells.RADIUS) > 1e-6 || Math.abs(Math.cos(a.tumble(30))) > 1e-5)
            throw new AssertionError("Shell did not bounce and settle");
        slow.advance(Shells.LIFE, Vec3.ZERO, FLOOR, Shells.LIMIT);
        if (!slow.active.isEmpty()) throw new AssertionError("Expired shell");
        var pool = new Shells();
        pool.spawn(START, UP, 0, 1, 0);
        if (pool.emittedCount() != 0) throw new AssertionError("Disabled shell");
        pool.spawn(START, UP, 0, 1, Shells.LIMIT);
        var first = pool.active.getFirst();
        for (int i = 2; i <= Shells.LIMIT + 1; i++) pool.spawn(START, UP, 0, i, Shells.LIMIT);
        if (pool.active.size() != Shells.LIMIT || first != pool.active.getLast())
            throw new AssertionError("Expected bounded oldest-first reuse");
        pool.advance(1, new Vec3(8, 0, 0), (from, to) -> {
            throw new AssertionError("Distant collision query");
        }, 8);
        if (pool.active.size() != 8) throw new AssertionError("Reduced budget");
        pool.advance(2, new Vec3(50, 0, 0), FLOOR, 8);
        if (!pool.active.isEmpty()) throw new AssertionError("Stale shells after teleport");
        pool.spawn(START, UP, 3, 100, Shells.LIMIT);
        pool.clear();
        if (!pool.active.isEmpty()) throw new AssertionError("Stale shells after release");
        for (int i = 1; i <= 31; i++) pool.spawn(START, UP, 0, 100 + i, Shells.MAX_LIMIT, i * .1f);
        if (pool.active.size() != 30 || Math.abs(pool.active.getFirst().tumble(0) - .2f) > .0001
                || pool.active.getFirst().scale(Shells.LIFE - 2) != .5f)
            throw new AssertionError("Unexpected prototype shell budget, rotation or fade");
    }
}
