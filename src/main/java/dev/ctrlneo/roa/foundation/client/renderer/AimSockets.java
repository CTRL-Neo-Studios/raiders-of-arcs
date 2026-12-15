package dev.ctrlneo.roa.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.ctrlmotion.api.SocketBinding;
import dev.ctrlneo.ctrlmotion.api.client.MotionItemRenderer;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import mod.azure.azurelib.common.model.AzBakedModel;
import mod.azure.azurelib.common.model.AzBone;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4fc;

/** RoA owns stack selection. Resolve bones on the live model on every draw, including after F3+T. */
public final class AimSockets {
    private AimSockets() {}

    /**
     * GameRenderer puts inverse camera rotation on the hand stack and the
     * matching rotation on RenderSystem. Fit in their combined view space,
     * then return to hand space before the draw applies the view matrix.
     */
    public static boolean fitInView(PoseStack poses, Matrix4fc view, AzBakedModel model,
                                    RigDefinition rig, ItemStack stack, float weight) {
        return fitInView(poses, view, model, rig, stack, weight, null);
    }

    public static boolean fitInView(PoseStack poses, Matrix4fc view, AzBakedModel model,
                                    RigDefinition rig, ItemStack stack, float weight, SocketBinding host) {
        if (!(weight > 0)) return false;
        var hand = poses.last();
        poses.pushPose();
        try {
            var screen = poses.last();
            var rotation = new Matrix3f(view);
            screen.pose().mulLocal(view);
            screen.normal().mulLocal(rotation);
            if (!fit(poses, model, rig, stack, weight, host)) return false;
            hand.pose().set(view).invert().mul(screen.pose());
            hand.normal().set(rotation).transpose().mul(screen.normal());
            return true;
        } finally {
            poses.popPose();
        }
    }

    public static boolean fit(PoseStack poses, AzBakedModel model, RigDefinition rig, ItemStack stack, float weight) {
        return fit(poses, model, rig, stack, weight, null);
    }

    public static boolean fit(PoseStack poses, AzBakedModel model, RigDefinition rig, ItemStack stack, float weight,
                              SocketBinding host) {
        if (!(weight > 0) || !Float.isFinite(weight)) return false;
        var attachments = stack.get(RoaDataComponents.GUN_ATTACHMENTS.get());
        if (attachments != null && !attachments.optic().isEmpty()
                && fitBinding(poses, model, rig, attachments.optic().get(RoaDataComponents.AIM_SOCKET.get()), weight))
            return true;
        if (fitBinding(poses, model, rig, stack.get(RoaDataComponents.AIM_SOCKET.get()), weight)) return true;

        if (fitBinding(poses, model, rig, host, weight)) return true;

        // Original rigs specify only a pivot. Preserve their authored rotation and depth.
        var pivot = find(model, rig, rig.sockets().get("aim"));
        if (pivot == null) return false;
        MotionItemRenderer.centerSocket(poses, model, pivot, Math.min(weight, 1));
        return true;
    }

    private static boolean fitBinding(PoseStack poses, AzBakedModel model, RigDefinition rig,
                                      SocketBinding binding, float weight) {
        if (binding == null || !binding.isValid()) return false;
        var socket = find(model, rig, binding.bone());
        return socket != null && MotionItemRenderer.fitSocket(poses, model, socket, binding, weight);
    }

    private static AzBone find(AzBakedModel model, RigDefinition rig, String name) {
        if (name == null) return null;
        var socket = model.getBoneOrNull(name);
        for (var bone = socket; bone != null; bone = bone.getParent()) {
            if (rig.root().equals(bone.getName())) return socket;
        }
        return null;
    }
}
