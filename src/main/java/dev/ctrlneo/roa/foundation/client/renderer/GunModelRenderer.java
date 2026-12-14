package dev.ctrlneo.roa.foundation.client.renderer;

import com.mojang.math.Axis;
import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.ctrlmotion.api.client.MotionItemRenderer;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import dev.ctrlneo.roa.foundation.client.AdsStateManager;
import dev.ctrlneo.roa.foundation.client.RecoilManager;
import mod.azure.azurelib.common.model.AzBone;
import mod.azure.azurelib.common.render.AzLayerRenderer;
import mod.azure.azurelib.common.render.AzRendererPipelineContext;
import mod.azure.azurelib.common.render.item.AzItemRendererPipeline;
import mod.azure.azurelib.common.render.item.AzItemRendererPipelineContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

final class GunModelRenderer extends MotionItemRenderer {
    private final RigDefinition rig;

    GunModelRenderer(AzItemRendererPipeline pipeline, AzLayerRenderer<UUID, ItemStack> layers, RigDefinition rig) {
        super(pipeline, layers);
        this.rig = rig;
    }

    @Override
    public void renderRecursively(AzRendererPipelineContext<UUID, ItemStack> context, AzBone bone, boolean rerender) {
        var view = ((AzItemRendererPipelineContext) context).getTransformType();
        var player = Minecraft.getInstance().player;
        if (!rig.root().equals(bone.getName()) || view == null || !view.firstPerson() || player == null
                || !player.getMainHandItem().is(context.animatable().getItem())
                || (view == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND) != (player.getMainArm() == HumanoidArm.RIGHT)) {
            super.renderRecursively(context, bone, rerender);
            return;
        }

        var poses = context.poseStack();
        poses.pushPose();
        try {
            float weight = AdsStateManager.weight(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
            var animator = itemRendererPipeline.getRenderer().getAnimator();
            if (animator instanceof GunAzItemAnimator gun) weight *= 1 - gun.reloadWeight();
            String aim = rig.sockets().get("aim");
            if (weight > 0 && aim != null) {
                AzBone socket = context.bakedModel().getBoneOrNull(aim);
                if (socket != null) centerSocket(poses, socket, weight);
            }
            // Kick follows socket fitting so the fit never cancels the impulse.
            float pitch = RecoilManager.itemPitch();
            float yaw = RecoilManager.itemYaw();
            if (pitch != 0 || yaw != 0) {
                poses.translate(0, pitch * .004f, pitch * .046f);
                poses.mulPose(Axis.XP.rotationDegrees(pitch * 1.6f));
                poses.mulPose(Axis.YP.rotationDegrees(-yaw));
                poses.mulPose(Axis.ZP.rotationDegrees(yaw * .85f));
            }
            super.renderRecursively(context, bone, rerender);
        } finally {
            poses.popPose();
        }
    }
}
