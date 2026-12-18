package dev.ctrlneo.roa.foundation;

import dev.ctrlneo.roa.foundation.client.renderer.AmmoItemRenderer;
import dev.ctrlneo.roa.foundation.data.structures.AmmoType;
import mod.azure.azurelib.common.animation.cache.AzIdentityRegistry;
import mod.azure.azurelib.common.render.item.AzItemRenderer;
import mod.azure.azurelib.common.render.item.AzItemRendererRegistry;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class RoaItemRenderers {
    public static class Entry {
        public Supplier<AzItemRenderer> renderer;
        public DeferredItem<?> mainItem;

        public Entry(Supplier<AzItemRenderer> renderer, DeferredItem<?> mainItem) {
            this.renderer = renderer;
            this.mainItem = mainItem;
        }
    }

    public static List<Entry> RENDERERS = new ArrayList<>();

    public static void registerIdentities() {
        RENDERERS.forEach(entry -> AzIdentityRegistry.register(entry.mainItem.get()));
    }

    public static void register() {
        RENDERERS.forEach(entry -> AzItemRendererRegistry.register(entry.renderer, entry.mainItem.get()));

        // Static ammo stacks don't need the per-stack animation IDs assigned to weapons.
        for (var ammo : AmmoType.values()) {
            AzItemRendererRegistry.register(ammo.getItem(), () -> new AmmoItemRenderer(ammo.getDeferredItem().getId()));
        }
    }
}
