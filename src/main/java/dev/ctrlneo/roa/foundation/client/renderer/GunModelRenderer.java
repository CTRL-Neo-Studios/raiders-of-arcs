package dev.ctrlneo.roa.foundation.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.ctrlmotion.api.client.MotionItemRenderer;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import dev.ctrlneo.roa.foundation.client.AdsStateManager;
import dev.ctrlneo.roa.foundation.client.RecoilManager;
import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.model.AzBone;
import mod.azure.azurelib.common.render.AzLayerRenderer;
import mod.azure.azurelib.common.render.AzRendererPipelineContext;
import mod.azure.azurelib.common.render.item.AzItemArmRenderUtil;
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
    public void handleAnimation(AzAnimator<?, ItemStack> animator, ItemStack stack, float frameDelta) {
        // AzureLib's context predicate restores the bind pose at draw time,
        // but would still evaluate the controllers for every world and GUI pass.
        var view = ((AzItemRendererPipelineContext) itemRendererPipeline.context()).getTransformType();
        if (view != null && view.firstPerson()) super.handleAnimation(animator, stack, frameDelta);
    }

    @Override
    public void renderRecursively(AzRendererPipelineContext<UUID, ItemStack> context, AzBone bone, boolean rerender) {
        var view = ((AzItemRendererPipelineContext) context).getTransformType();
        if (view == null || !view.firstPerson()) {
            if (!AzItemArmRenderUtil.isArmBone(bone)
                    && !bone.getName().equals(rig.sockets().get("leftUpperArm"))
                    && !bone.getName().equals(rig.sockets().get("rightUpperArm")))
                super.renderRecursively(context, bone, rerender);
            return;
        }
        var player = Minecraft.getInstance().player;
        if (!rig.root().equals(bone.getName()) || player == null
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
            if (weight > 0) AimSockets.fitInView(poses, RenderSystem.getModelViewMatrix(),
                    context.bakedModel(), rig, context.animatable(), weight);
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
