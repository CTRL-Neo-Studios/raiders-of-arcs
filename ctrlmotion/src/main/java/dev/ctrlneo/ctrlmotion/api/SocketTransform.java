package dev.ctrlneo.ctrlmotion.api;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** Immutable socket-local to model transform. Retains scale, shear and handedness. */
public final class SocketTransform {
    private final Matrix4f transform;

    public SocketTransform(Matrix4fc matrix) {
        transform = new Matrix4f(matrix);
        if (!transform.isFinite()) throw new IllegalArgumentException("Non-finite socket transform");
    }

    /** Caller-owned copy. Translation and local matrix coordinates are in blocks. */
    public Matrix4f matrix() { return new Matrix4f(transform); }

    public Vec3 origin() { return new Vec3(transform.m30(), transform.m31(), transform.m32()); }

    /** Apply a local offset in model pixels, returning a point in blocks. */
    public Vec3 point(Vec3 pixels) {
        return new Vec3(transform.transformPosition(pixels.toVector3f().mul(1f / 16)));
    }

    public Vec3 direction(Vec3 axis) {
        return new Vec3(transform.transformDirection(axis.toVector3f())).normalize();
    }

    /** Compose with a host-provided model-to-view or model-to-world matrix. */
    public SocketTransform inSpace(Matrix4fc parent) {
        return new SocketTransform(new Matrix4f(parent).mul(transform));
    }
}
