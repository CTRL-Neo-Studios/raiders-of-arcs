package dev.ctrlneo.roa.foundation.client.renderer;

import dev.ctrlneo.roa.foundation.animations.animators.GunAzItemAnimator;
import dev.ctrlneo.roa.foundation.utils.Reference;
import mod.azure.azurelib.common.render.item.AzItemRenderer;
import mod.azure.azurelib.common.render.item.AzItemRendererPipeline;
import mod.azure.azurelib.common.render.item.AzItemRendererConfig;

public class GunItemRenderer extends AzItemRenderer {
    public GunItemRenderer(String name) {
        super(AzItemRendererConfig.builder(
                Reference.of("geo/item/weapons/%s.geo.json", name), Reference.of("textures/item/weapons/%s.png", name))
                .setAnimatorProvider(() -> new GunAzItemAnimator(name))
                .useSeparateFirstPersonAnimator()
                .setModelRenderer((pipeline, layers) -> new GunModelRenderer((AzItemRendererPipeline) pipeline, layers))
                .useNewOffset(true)
                .build());
    }
}
