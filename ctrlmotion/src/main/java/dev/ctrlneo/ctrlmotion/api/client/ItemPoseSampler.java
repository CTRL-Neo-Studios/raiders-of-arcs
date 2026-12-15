package dev.ctrlneo.ctrlmotion.api.client;

import dev.ctrlneo.ctrlmotion.api.MotionFrame;
import mod.azure.azurelib.common.animation.AzAnimator;
import mod.azure.azurelib.common.animation.cache.AzIdentifiableItemStackAnimatorCache;
import mod.azure.azurelib.common.animation.cache.AzItemIdentity;
import mod.azure.azurelib.common.animation.impl.AzItemAnimatorView;
import mod.azure.azurelib.common.animation.molang.AzMolangQueryContext;
import mod.azure.azurelib.common.render.AzProvider;
import mod.azure.azurelib.common.render.item.AzItemRendererConfig;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/** Evaluate the same private model the item renderer will draw, before the camera is computed. */
public final class ItemPoseSampler {
    private final AzProvider<UUID, ItemStack> provider;
    private final AzItemRendererConfig config;

    public ItemPoseSampler(AzItemRendererConfig config) {
        this.config = config;
        provider = new AzProvider<>(config::createAnimator, config::modelLocation, AzItemIdentity::resolve);
    }

    public AzAnimator<UUID, ItemStack> evaluate(LivingEntity holder, ItemStack stack, ItemDisplayContext display,
                                               MotionFrame.Time time) {
        var view = config.animatorView(display);
        var oldView = AzItemAnimatorView.push(view);
        var queries = AzMolangQueryContext.INSTANCE;
        var oldDisplay = queries.setItemDisplayContext(display);
        queries.pushItemHolder(holder);
        try {
            provider.provideAnimator(holder, stack);
            // A template replacement may cause the provider to offer a second animator.
            // AzureLib retains the one already registered for this view.
            var animator = AzIdentifiableItemStackAnimatorCache.getInstance().getOrNull(stack, view);
            if (animator != null && !animator.context().boneCache().isEmpty()) {
                if (animator.context().timer() instanceof FrameAnimationTimer clock) clock.sample(time);
                animator.animate(stack, time.partialTick());
                return animator;
            }
            return null;
        } finally {
            queries.popItemHolder();
            queries.setItemDisplayContext(oldDisplay);
            AzItemAnimatorView.restore(oldView);
        }
    }
}
