package dev.ctrlneo.ctrlmotion.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import mod.azure.azurelib.common.model.AzBone;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Transfers the last item pass to the next camera pass. Each sample is consumed
 * once and only by the same source instance. Never retain bones across frames.
 */
public final class CameraTrack<T> {
    private final Vector3f pending = new Vector3f();
    private final Vector3f current = new Vector3f();
    private T source;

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
