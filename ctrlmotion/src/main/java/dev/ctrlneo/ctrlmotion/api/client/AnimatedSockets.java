package dev.ctrlneo.ctrlmotion.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.ctrlmotion.api.SocketTransform;
import mod.azure.azurelib.common.model.AzBakedModel;
import mod.azure.azurelib.common.model.AzBone;
import mod.azure.azurelib.common.util.client.RenderUtils;

import java.util.HashMap;
import java.util.Map;

/** Evaluate after pose modifiers, before display transforms. No live bones escape the sample. */
public final class AnimatedSockets {
    private AnimatedSockets() {}

    public static Map<String, SocketTransform> sample(AzBakedModel model, RigDefinition rig) {
        if (model == null || rig.sockets().isEmpty()) return Map.of();
        var result = new HashMap<String, SocketTransform>();
        var poses = new PoseStack();
        rig.sockets().forEach((role, name) -> {
            var bone = model.getBoneOrNull(name);
            if (bone == null) return;
            poses.pushPose();
            pivot(poses, model, bone);
            var matrix = poses.last().pose();
            if (matrix.isFinite() && matrix.determinant3x3() != 0)
                result.put(role, new SocketTransform(matrix));
            poses.popPose();
        });
        return Map.copyOf(result);
    }

    static void pivot(PoseStack poses, AzBakedModel model, AzBone bone) {
        applyParents(poses, model, bone.getParent());
        RenderUtils.translateMatrixToBone(poses, bone);
        RenderUtils.translateToPivotPoint(poses, bone);
        RenderUtils.rotateMatrixAroundBone(poses, bone);
        RenderUtils.scaleMatrixForBone(poses, bone);
    }

    private static void applyParents(PoseStack poses, AzBakedModel model, AzBone bone) {
        if (bone == null) return;
        // AzureLib deep copies share parent metadata with the template.
        applyParents(poses, model, bone.getParent());
        RenderUtils.prepMatrixForBone(poses, model == null ? bone : model.getBoneOrNull(bone.getName()));
    }
}
