package dev.ctrlneo.ctrlmotion.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ctrlneo.ctrlmotion.api.MotionFrame.Rotation;
import mod.azure.azurelib.common.model.AzBone;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Use sample and applyToHand for an evaluated frame. For hosts that render the item
 * after the camera and cannot evaluate early, capture and consume transfer one sample.
 */
public final class CameraTrack<T> {
    private final Vector3f pending = new Vector3f();
    private final Vector3f current = new Vector3f();
    private T source;

    /** Copy the evaluated rotation. No live bone reference escapes the pose pass. */
    public static Rotation sample(AzBone bone, float strength) {
        if (bone == null || strength == 0) return Rotation.ZERO;
        return new Rotation((float) -Math.toDegrees(bone.getRotX() * strength),
                (float) -Math.toDegrees(bone.getRotY() * strength),
                (float) -Math.toDegrees(bone.getRotZ() * strength));
    }

    public static void applyToHand(PoseStack poses, Rotation rotation) {
        if (rotation.pitch() != 0 || rotation.yaw() != 0 || rotation.roll() != 0)
            poses.mulPose(new Quaternionf().rotationYXZ((float) -Math.toRadians(rotation.yaw()),
                    (float) -Math.toRadians(rotation.pitch()), (float) -Math.toRadians(rotation.roll())).conjugate());
    }

    public void capture(T source, AzBone bone) {
        this.source = source;
        pending.set(bone.getRotX(), bone.getRotY(), bone.getRotZ());
    }

    /** Pass null if the view is inactive. Angles use NeoForge camera conventions. */
    public void consume(T active, float strength) {
        current.zero();
        if (source != null && source == active) current.set(pending).mul(strength);
        source = null;
    }

    public float pitchDegrees() { return (float) -Math.toDegrees(current.x); }
    public float yawDegrees() { return (float) -Math.toDegrees(current.y); }
    public float rollDegrees() { return (float) -Math.toDegrees(current.z); }

    /** Match the item's view to the rotation already applied in the world pass. */
    public void applyToHand(PoseStack poses) {
        if (current.lengthSquared() != 0)
            poses.mulPose(new Quaternionf().rotationYXZ(current.y, current.x, current.z).conjugate());
    }
}
