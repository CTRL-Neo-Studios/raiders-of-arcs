package dev.ctrlneo.ctrlmotion.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ctrlneo.ctrlmotion.api.SocketBinding;
import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.model.AzBakedModel;
import mod.azure.azurelib.common.model.AzBone;
import mod.azure.azurelib.common.render.AzLayerRenderer;
import mod.azure.azurelib.common.render.item.AzItemModelRenderer;
import mod.azure.azurelib.common.render.item.AzItemRendererPipeline;
import mod.azure.azurelib.common.util.client.RenderUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;

/** AzureLib item adapter. Resolves animated pivots from the current frame only. */
public class MotionItemRenderer extends AzItemModelRenderer {
    public MotionItemRenderer(AzItemRendererPipeline pipeline, AzLayerRenderer<UUID, ItemStack> layers) {
        super(pipeline, layers);
    }

    @Override
    public void handleAnimation(AzAnimator<?, ItemStack> animator, ItemStack stack, float frameDelta) {
        // AzureLib 3.2.11 passes elapsed ticks per frame here. Use the same
        // fractional position within the game tick as GameRenderer.getFov.
        super.handleAnimation(animator, stack, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
    }

    /** Evaluate the empty group's animated pivot in the current hand view.
     * Center X and Y only. The authored pose controls depth and roll. */
    public static void centerSocket(PoseStack poses, AzBone socket, float weight) {
        centerSocket(poses, null, socket, weight);
    }

    public static void centerSocket(PoseStack poses, AzBakedModel model, AzBone socket, float weight) {
        poses.pushPose();
        float x, y;
        try {
            applyParents(poses, model, socket.getParent());
            RenderUtils.translateMatrixToBone(poses, socket);
            RenderUtils.translateToPivotPoint(poses, socket);
            x = poses.last().pose().m30();
            y = poses.last().pose().m31();
        } finally {
            poses.popPose();
        }
        poses.last().pose().translateLocal(-x * weight, -y * weight, 0);
    }

    /**
     * Rotate the entire rig around the animated anchor while moving that anchor
     * toward screen center at the authored pivot depth. The hand transform is
     * already in the pose, including any reflection. Never reflect the rig again.
     * Returns false without changing the pose if this frame cannot be resolved.
     */
    public static boolean fitSocket(PoseStack poses, AzBone socket, SocketBinding binding, float weight) {
        return fitSocket(poses, null, socket, binding, weight);
    }

    public static boolean fitSocket(PoseStack poses, AzBakedModel model, AzBone socket, SocketBinding binding, float weight) {
        if (socket == null || !binding.isValid() || !Float.isFinite(weight)) return false;
        float t = Math.clamp(weight, 0f, 1f);
        if (t == 0) return true;

        Vector3f anchor, forward, up;
        float depth;
        poses.pushPose();
        try {
            applyParents(poses, model, socket.getParent());
            RenderUtils.translateMatrixToBone(poses, socket);
            RenderUtils.translateToPivotPoint(poses, socket);
            RenderUtils.rotateMatrixAroundBone(poses, socket);
            RenderUtils.scaleMatrixForBone(poses, socket);
            var frame = poses.last().pose();
            depth = frame.m32();
            anchor = frame.transformPosition(binding.eyeOffset().toVector3f().mul(1f / 16));
            forward = frame.transformDirection(binding.forward().toVector3f()).normalize();
            up = frame.transformDirection(binding.up().toVector3f()).normalize();
        } finally {
            poses.popPose();
        }
        if (!anchor.isFinite() || !forward.isFinite() || !up.isFinite()
                || Math.abs(forward.dot(up)) >= .999999f) return false;

        var correction = new Quaternionf().lookAlong(forward, up);
        if (t < 1) correction = new Quaternionf().slerp(correction, t);
        var target = new Vector3f(anchor).lerp(new Vector3f(0, 0, depth), t);
        // Pre-multiply in view space, keeping the normal matrix in step with the pose.
        var shift = target.sub(anchor.rotate(correction));
        if (!shift.isFinite()) return false;
        var pose = poses.last();
        pose.pose().rotateLocal(correction).translateLocal(shift.x, shift.y, shift.z);
        pose.normal().rotateLocal(correction);
        return true;
    }

    private static void applyParents(PoseStack poses, AzBakedModel model, AzBone bone) {
        if (bone == null) return;
        // AzureLib deep copies share metadata. Parent links can point back to
        // the template, so read the actual transforms from this render's copy.
        applyParents(poses, model, bone.getParent());
        RenderUtils.prepMatrixForBone(poses, model == null ? bone : model.getBoneOrNull(bone.getName()));
    }
}
