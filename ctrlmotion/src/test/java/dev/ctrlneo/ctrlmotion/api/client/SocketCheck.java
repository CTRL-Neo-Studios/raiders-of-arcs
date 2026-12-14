package dev.ctrlneo.ctrlmotion.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import mod.azure.azurelib.common.model.AzBone;
import mod.azure.azurelib.common.model.AzBoneMetadata;
import mod.azure.azurelib.common.util.client.RenderUtils;

public final class SocketCheck {
    public static void run() {
        var poses = new PoseStack();
        poses.translate(.4f, -.5f, -1f);
        var body = new AzBone(new AzBoneMetadata(false, 0., false, "body", null, false));
        body.updatePivot(0, 6, 0);
        body.updatePosition(3, 2, 0);
        body.updateRotation(.05f, .1f, .75f);
        var socket = new AzBone(new AzBoneMetadata(false, 0., false, "roa_aim", body, false));
        socket.updatePivot(6, 12, -4);
        float initialX = 0, initialY = 0;
        for (float weight : new float[]{0, .5f, 1}) {
            poses.pushPose();
            var base = poses.last().pose();
            float x = base.m30(), z = base.m32();
            MotionItemRenderer.centerSocket(poses, socket, weight);
            if (base.m32() != z || (weight == 0 && base.m30() != x)) throw new AssertionError("Socket drift");
            RenderUtils.prepMatrixForBone(poses, body);
            RenderUtils.translateToPivotPoint(poses, socket);
            if (weight == 0) {
                initialX = base.m30();
                initialY = base.m31();
            }
            if (Math.hypot(base.m30() - initialX * (1 - weight), base.m31() - initialY * (1 - weight)) > 1e-5)
                throw new AssertionError("Socket missed center");
            poses.popPose();
        }
    }
}
