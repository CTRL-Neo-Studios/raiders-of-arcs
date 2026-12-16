package dev.ctrlneo.roa.foundation.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.ctrlmotion.api.client.MotionItemRenderer;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.model.AzBone;
import mod.azure.azurelib.common.render.AzLayerRenderer;
import mod.azure.azurelib.common.render.AzRendererPipelineContext;
import mod.azure.azurelib.common.render.item.AzItemArmRenderUtil;
import mod.azure.azurelib.common.render.item.AzItemRendererPipeline;
import mod.azure.azurelib.common.render.item.AzItemRendererPipelineContext;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;
import java.util.function.Supplier;

final class GunModelRenderer extends MotionItemRenderer {
    private final Supplier<RigProfile> profile;

    GunModelRenderer(AzItemRendererPipeline pipeline, AzLayerRenderer<UUID, ItemStack> layers, Supplier<RigProfile> profile) {
        super(pipeline, layers);
        this.profile = profile;
    }

    @Override
    public void handleAnimation(AzAnimator<?, ItemStack> animator, ItemStack stack, float frameDelta) {
        // AzureLib's context predicate restores the bind pose at draw time,
        // but would still evaluate the controllers for every world and GUI pass.
        var view = ((AzItemRendererPipelineContext) itemRendererPipeline.context()).getTransformType();
        if (view == null || !view.firstPerson()) return;
        var main = GunAnimationStateManager.mainView(stack, view);
        if (main != null && main.state().frame() != null && animator instanceof GunAzItemAnimator gun
                && gun.sampledAt(main.state().frame().time())) return;
        super.handleAnimation(animator, stack, frameDelta);
    }

    private static boolean isArm(RigProfile.Hand hand, AzBone bone) {
        return hand != null && bone.getName().equals(hand.arm());
    }

    @Override
    public void renderRecursively(AzRendererPipelineContext<UUID, ItemStack> context, AzBone bone, boolean rerender) {
        var active = profile.get();
        var rig = active.rig();
        var view = ((AzItemRendererPipelineContext) context).getTransformType();
        if (view == null || !view.firstPerson()) {
            var capture = GunItemRenderer.heldItemCapture;
            if (!rerender && capture != null && rig.root().equals(bone.getName())
                    && (view == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || view == ItemDisplayContext.THIRD_PERSON_LEFT_HAND)) {
                capture.capture(context.animatable(), view, active, context.bakedModel(), context.poseStack().last().pose());
            }
            if (!AzItemArmRenderUtil.isArmBone(bone)
                    && !isArm(active.hands().get("left"), bone) && !isArm(active.hands().get("right"), bone))
                super.renderRecursively(context, bone, rerender);
            return;
        }
        var main = rig.root().equals(bone.getName()) ? GunAnimationStateManager.mainView(context.animatable(), view) : null;
        if (main == null || main.state().frame() == null) {
            super.renderRecursively(context, bone, rerender);
            return;
        }

        var poses = context.poseStack();
        poses.pushPose();
        try {
            var frame = main.state().frame();
            float weight = frame.pose().aim() * (1 - frame.pose().reload());
            if (weight > 0) AimSockets.fitInView(poses, RenderSystem.getModelViewMatrix(),
                    context.bakedModel(), rig, context.animatable(), weight, active.aimSocket());
            // Kick follows socket fitting so the fit never cancels the impulse.
            float pitch = frame.impulse().itemPitch();
            float yaw = frame.impulse().itemYaw();
            if (pitch != 0 || yaw != 0) {
                poses.translate(0, pitch * .004f, pitch * .046f);
                poses.mulPose(Axis.XP.rotationDegrees(pitch * 1.6f));
                poses.mulPose(Axis.YP.rotationDegrees(-yaw));
                poses.mulPose(Axis.ZP.rotationDegrees(yaw * .85f));
            }
            if (!rerender) main.state().effects().anchor(frame, poses.last().pose());
            super.renderRecursively(context, bone, rerender);
        } finally {
            poses.popPose();
        }
    }
}
