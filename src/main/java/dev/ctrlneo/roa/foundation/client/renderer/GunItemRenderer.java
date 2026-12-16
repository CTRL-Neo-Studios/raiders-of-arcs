package dev.ctrlneo.roa.foundation.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.ctrlmotion.api.RigProfile;
import dev.ctrlneo.ctrlmotion.api.client.ItemPoseSampler;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import dev.ctrlneo.roa.foundation.client.RoaRigProfiles;
import mod.azure.azurelib.common.animation.cache.AzIdentifiableItemStackAnimatorCache;
import mod.azure.azurelib.common.animation.cache.AzItemIdentity;
import mod.azure.azurelib.common.model.AzBakedModel;
import mod.azure.azurelib.common.render.item.AzItemRenderer;
import mod.azure.azurelib.common.render.item.AzItemRendererConfig;
import mod.azure.azurelib.common.render.item.AzItemRendererPipeline;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import org.joml.Matrix4fc;

import java.util.function.Supplier;

public class GunItemRenderer extends AzItemRenderer {
    /** Optional client callback. The baked model and pose are valid only during this draw. */
    public interface HeldItemCapture {
        void capture(ItemStack stack, ItemDisplayContext view, RigProfile profile, AzBakedModel model, Matrix4fc pose);
    }

    static HeldItemCapture heldItemCapture;
    public static void setHeldItemCapture(HeldItemCapture capture) { heldItemCapture = capture; }

    private final Supplier<RigProfile> profile;
    private final ItemPoseSampler sampler;

    public GunItemRenderer(String name) {
        this(RoaRigProfiles.handle(name));
    }

    public GunItemRenderer(RigDefinition rig) {
        this(RoaRigProfiles.defaults(rig));
    }

    private GunItemRenderer(RigProfile fixed) {
        this(() -> fixed);
    }

    private GunItemRenderer(Supplier<RigProfile> profile) {
        super(AzItemRendererConfig.builder(stack -> profile.get().rig().geometry(), stack -> profile.get().rig().texture())
                .setAnimatorProvider(() -> new GunAzItemAnimator(profile.get()))
                .useSeparateFirstPersonAnimator()
                .setShouldAnimateInContext(view -> view != null && view.firstPerson())
                .setModelRenderer((pipeline, layers) -> new GunModelRenderer((AzItemRendererPipeline) pipeline, layers, profile))
                .useNewOffset(true)
                .build());
        this.profile = profile;
        this.sampler = new ItemPoseSampler(config());
    }

    public GunAzItemAnimator sample(LivingEntity holder, ItemStack stack, ItemDisplayContext view, MotionFrame.Time time) {
        refresh(stack, view);
        if (sampler.evaluate(holder, stack, view, time) instanceof GunAzItemAnimator gun) {
            gun.markSampled(time);
            return gun;
        }
        return null;
    }

    // AzureLib caches by stack UUID and view. An edited layer order or hand chain
    // needs a new animator before the provider resolves the model for this draw.
    private void refresh(ItemStack stack, ItemDisplayContext display) {
        var cache = AzIdentifiableItemStackAnimatorCache.getInstance();
        if (cache.getOrNull(stack, config().animatorView(display)) instanceof GunAzItemAnimator animator
                && animator.profile() != profile.get()) {
            cache.remove(AzItemIdentity.resolve(stack));
        }
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext display, PoseStack poses, MultiBufferSource buffers, int light) {
        stack = GunAnimationStateManager.renderStack(stack, display);
        refresh(stack, display);
        super.renderByItem(stack, display, poses, buffers, light);
        if (display.firstPerson()) {
            var main = GunAnimationStateManager.mainView(stack, display);
            if (main != null) main.state().effects().submit(buffers);
        }
    }

    @Override
    public void renderByGui(ItemStack stack, ItemDisplayContext display, PoseStack poses, MultiBufferSource buffers, int light) {
        refresh(stack, display);
        super.renderByGui(stack, display, poses, buffers, light);
    }
}
