package dev.ctrlneo.roa.foundation.client.renderer;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;

/** Local cosmetic motion, in blocks and fractional game ticks. No entities or server clock. */
final class Shells {
    static final int LIMIT = 24;
    static final int MAX_LIMIT = 30;
    static final double LIFE = 32;
    static final double RADIUS = .022;
    private static final double STEP = .5;

    record Contact(Vec3 point, Vec3 normal) {}
    interface Collision {
        Contact trace(Vec3 start, Vec3 end);
    }

    static final class Shell {
        private Vec3 from, to, velocity;
        private double birth, until, speed, yaw, rest;
        private float initialRoll;
        private int bounces;
        private boolean grounded;

        void launch(Vec3 position, Vec3 direction, double now, long run, float roll) {
            from = to = position;
            double variation = Math.sin(run * 2.4);
            velocity = direction.normalize().scale(.192 + variation * .012);
            birth = until = now;
            speed = .81 + variation * .22;
            initialRoll = roll;
            yaw = Math.atan2(direction.x, direction.z);
            bounces = 0;
            grounded = false;
            rest = 0;
        }

        private void step(Collision collision) {
            from = to;
            velocity = velocity.add(0, -.028 * STEP, 0);
            Vec3 next = from.add(velocity.scale(STEP));
            Contact hit = collision == null ? null : collision.trace(from, next);
            if (hit == null) {
                to = next;
                return;
            }
            var n = hit.normal();
            to = hit.point().add(n.scale(RADIUS));
            double incident = velocity.dot(n);
            velocity = velocity.subtract(n.scale(incident)).scale(.63).add(n.scale(-incident * .33));
            if (++bounces >= 5 || n.y > .9 && velocity.y < .042) {
                grounded = true;
                rest = until - birth;
            }
        }

        private void advance(double now, Collision collision) {
            while (until < now && !grounded) {
                until += STEP;
                step(collision);
            }
        }

        Vec3 position(double now) {
            return from.lerp(to, Math.clamp(1 - (until - now) / STEP, 0, 1));
        }

        float yaw() { return (float) yaw; }
        float tumble(double now) {
            double age = now - birth;
            if (!grounded || age < rest) return (float) (initialRoll + age * speed);
            // Settle on the nearest side without snapping the angle on the last impact.
            double angle = initialRoll + rest * speed;
            double flat = (Math.floor(angle / Math.PI) + .5) * Math.PI;
            return (float) (angle + (flat - angle) * Math.min(1, (age - rest) / 2));
        }
        float scale(double now) { return (float) Math.clamp((birth + LIFE - now) / 4, 0, 1); }
    }

    final ArrayDeque<Shell> active = new ArrayDeque<>(LIMIT);
    private long lastRun;
    private boolean emitted;
    private int count;

    void spawn(Vec3 position, Vec3 direction, double now, long run, int limit) {
        spawn(position, direction, now, run, limit, 0);
    }

    void spawn(Vec3 position, Vec3 direction, double now, long run, int limit, float roll) {
        if (limit <= 0 || emitted && run <= lastRun || !position.toVector3f().isFinite()
                || !direction.toVector3f().isFinite() || direction.lengthSqr() < 1e-8) return;
        lastRun = run;
        emitted = true;
        count++;
        Shell shell = active.size() >= Math.min(limit, MAX_LIMIT) ? active.removeFirst() : new Shell();
        shell.launch(position, direction, now, run, roll);
        active.addLast(shell);
    }

    void advance(double now, Vec3 camera, Collision collision, int limit) {
        while (active.size() > Math.max(0, limit)) active.removeFirst();
        var iterator = active.iterator();
        while (iterator.hasNext()) {
            Shell shell = iterator.next();
            double distance = shell.to.distanceToSqr(camera);
            if (now < shell.birth || now - shell.birth >= LIFE || distance > 144) {
                iterator.remove();
                continue;
            }
            shell.advance(now, distance <= 36 ? collision : null);
        }
    }

    int emittedCount() { return count; }
    void clear() { active.clear(); }
}
