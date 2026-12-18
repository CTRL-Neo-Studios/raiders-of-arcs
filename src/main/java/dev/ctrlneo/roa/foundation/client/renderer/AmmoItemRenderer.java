package dev.ctrlneo.roa.foundation.client.renderer;

import mod.azure.azurelib.common.render.item.AzItemRenderer;
import mod.azure.azurelib.common.render.item.AzItemRendererConfig;
import net.minecraft.resources.ResourceLocation;

public final class AmmoItemRenderer extends AzItemRenderer {
    public AmmoItemRenderer(ResourceLocation id) {
        super(AzItemRendererConfig.builder(
                        id.withPath(path -> "geo/item/ammo/" + path + ".geo.json"),
                        id.withPath(path -> "textures/item/ammo/" + path + ".png"))
                .useNewOffset(true)
                .disableAnimationInAllContexts()
                .build());
    }
}
