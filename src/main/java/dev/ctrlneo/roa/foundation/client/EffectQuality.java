package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.roa.RoaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;

/** Apply the stricter of the global particle setting and the local weapon preference. */
public final class EffectQuality {
    private EffectQuality() {}

    public static int budget(int configured, int reduced) {
        var vanilla = Minecraft.getInstance().options.particles().get();
        var local = RoaConfig.CLIENT.particleQuality.get();
        if (vanilla == ParticleStatus.MINIMAL || local == RoaConfig.Client.ParticleQuality.MINIMAL) return 0;
        if (vanilla == ParticleStatus.DECREASED || local == RoaConfig.Client.ParticleQuality.REDUCED)
            return Math.min(configured, reduced);
        return configured;
    }

    public static boolean particles() {
        return budget(1, 1) != 0;
    }

    public static int cartridges(int capacity) {
        if (!RoaConfig.CLIENT.firstPersonShells.get()) return 0;
        return budget(Math.min(capacity, RoaConfig.CLIENT.maxCartridges.get()), capacity / 3);
    }

    public static int trails() {
        return RoaConfig.CLIENT.showTrails.get() ? budget(RoaConfig.CLIENT.maxTrails.get(), 24) : 0;
    }
}
