package dev.ctrlneo.roa.foundation.client.renderer;

import dev.ctrlneo.ctrlmotion.api.RigDefinition;
import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import mod.azure.azurelib.common.render.item.AzItemRenderer;
import mod.azure.azurelib.common.render.item.AzItemRendererPipeline;
import mod.azure.azurelib.common.render.item.AzItemRendererConfig;

public class GunItemRenderer extends AzItemRenderer {
    public GunItemRenderer(String name) {
        this(GunAzItemAnimator.defaultRig(name));
    }

    public GunItemRenderer(RigDefinition rig) {
        super(AzItemRendererConfig.builder(rig.geometry(), rig.texture())
                .setAnimatorProvider(() -> new GunAzItemAnimator(rig))
                .useSeparateFirstPersonAnimator()
                .setShouldAnimateInContext(view -> view != null && view.firstPerson())
                .setModelRenderer((pipeline, layers) -> new GunModelRenderer((AzItemRendererPipeline) pipeline, layers, rig))
                .useNewOffset(true)
                .build());
    }
}
