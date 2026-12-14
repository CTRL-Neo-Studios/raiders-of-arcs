package dev.ctrlneo.ctrlmotion.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.model.AzBone;
import mod.azure.azurelib.common.render.AzLayerRenderer;
import mod.azure.azurelib.common.render.item.AzItemModelRenderer;
import mod.azure.azurelib.common.render.item.AzItemRendererPipeline;
import mod.azure.azurelib.common.util.client.RenderUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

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
        poses.pushPose();
        float x, y;
        try {
            applyParents(poses, socket.getParent());
            RenderUtils.translateMatrixToBone(poses, socket);
            RenderUtils.translateToPivotPoint(poses, socket);
            x = poses.last().pose().m30();
            y = poses.last().pose().m31();
        } finally {
            poses.popPose();
        }
        poses.last().pose().translateLocal(-x * weight, -y * weight, 0);
    }

    private static void applyParents(PoseStack poses, AzBone bone) {
        if (bone == null) return;
        applyParents(poses, bone.getParent());
        RenderUtils.prepMatrixForBone(poses, bone);
    }
}
