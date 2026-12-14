package dev.ctrlneo.ctrlmotion.api;

import net.minecraft.world.phys.Vec3;

/**
 * A view anchor on an animated bone. Directions and offset use bone-local axes.
 * Offset is measured from the pivot in model pixels. The view faces -Z with +Y up.
 */
public record SocketBinding(String bone, Vec3 forward, Vec3 up, Vec3 eyeOffset) {
    public static final Vec3 FORWARD = new Vec3(0, 0, -1);
    public static final Vec3 UP = new Vec3(0, 1, 0);

    public SocketBinding(String bone) {
        this(bone, FORWARD, UP, Vec3.ZERO);
    }

    public boolean isValid() {
        if (bone == null || bone.isBlank() || !finite(forward) || !finite(up) || !finite(eyeOffset)) return false;
        double product = forward.lengthSqr() * up.lengthSqr();
        return product > 0 && forward.cross(up).lengthSqr() > 1e-8 * product;
    }

    private static boolean finite(Vec3 v) {
        return v != null && Float.isFinite((float) v.x) && Float.isFinite((float) v.y) && Float.isFinite((float) v.z);
    }
}
