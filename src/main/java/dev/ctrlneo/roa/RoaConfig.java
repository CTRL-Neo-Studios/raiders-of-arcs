package dev.ctrlneo.roa;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

@EventBusSubscriber(modid = Roa.MODID)
public class RoaConfig {

    // ========== Client Config ==========
    public static class Client {
        public enum ParticleQuality { AUTO, REDUCED, MINIMAL }

        public final ModConfigSpec.BooleanValue photonEffects;
        public final ModConfigSpec.EnumValue<ParticleQuality> particleQuality;
        public final ModConfigSpec.DoubleValue exposureStrength;
        public final ModConfigSpec.IntValue maxCartridges;
        public final ModConfigSpec.BooleanValue showTrails;
        public final ModConfigSpec.IntValue maxTrails;
        public final ModConfigSpec.IntValue maxImpactEmitters;
        public final ModConfigSpec.IntValue maxDecals;
        public final ModConfigSpec.IntValue maxDecalsPerChunk;
        public final ModConfigSpec.DoubleValue decalLifetimeScale;
        public final ModConfigSpec.DoubleValue impactGlowStrength;

        // Accessibility
        public final ModConfigSpec.BooleanValue toggleAds;
        public final ModConfigSpec.DoubleValue cameraMotion;
        public final ModConfigSpec.DoubleValue flashStrength;
        public final ModConfigSpec.BooleanValue firstPersonSmoke;
        public final ModConfigSpec.BooleanValue firstPersonShells;
        public final ModConfigSpec.BooleanValue impactParticles;
        public final ModConfigSpec.BooleanValue impactDecals;

        public final ModConfigSpec.DoubleValue aimBlendScale;
        public final ModConfigSpec.DoubleValue sprintBlendSeconds;
        public final ModConfigSpec.DoubleValue actionBlendSeconds;
        public final ModConfigSpec.DoubleValue handFitStrength;
        public final ModConfigSpec.DoubleValue itemKick;
        public final ModConfigSpec.DoubleValue itemKickRiseSeconds;
        public final ModConfigSpec.DoubleValue itemKickReturnSeconds;
        public final ModConfigSpec.DoubleValue kickRiseSeconds;
        public final ModConfigSpec.DoubleValue kickReturnSeconds;

        // Aiming
        public final ModConfigSpec.DoubleValue adsFovMultiplier;
        public final ModConfigSpec.DoubleValue adsSensitivityMultiplier;

        // Visual
        public final ModConfigSpec.BooleanValue showCrosshairWhileAds;
        public final ModConfigSpec.BooleanValue showAmmoCounter;
        public final ModConfigSpec.BooleanValue showFireModeIndicator;

        // Audio
        public final ModConfigSpec.DoubleValue gunSoundVolume;
        public final ModConfigSpec.DoubleValue reloadSoundVolume;

        Client(ModConfigSpec.Builder builder) {
            builder.push("accessibility");
            flashStrength = builder.comment("First-person flash opacity. Zero disables flashes.")
                    .defineInRange("flashStrength", 0.85, 0.0, 1.0);
            firstPersonSmoke = builder.comment("Allow local smoke particles from animation cues.")
                    .define("firstPersonSmoke", true);
            firstPersonShells = builder.comment("Spinning shells from local animation cues. Minimal particles also disables them.")
                    .define("firstPersonShells", true);
            impactParticles = builder.comment("Material particles on block impacts. Minimal particles disables these.")
                    .define("impactParticles", true);
            impactDecals = builder.comment("Temporary surface marks on block impacts, including their initial glow.")
                    .define("impactDecals", true);

            toggleAds = builder
                    .comment("If true, ADS is toggled on/off with right-click.",
                            "If false, you must hold right-click to ADS.")
                    .define("toggleAds", false);

            cameraMotion = builder
                    .comment("First-person animation camera motion. Set to 0 to disable.")
                    .defineInRange("cameraMotion", 1.0, 0.0, 1.0);

            builder.pop();

            builder.push("animation");
            handFitStrength = builder.comment("First-person hand target influence. Zero keeps the original arm tracks.")
                    .defineInRange("handFitStrength", 1.0, 0.0, 1.0);
            aimBlendScale = builder.comment("Multiplier on the item ADS time. Higher gives a softer blend.")
                    .defineInRange("aimBlendScale", 1.0, 0.25, 3.0);
            sprintBlendSeconds = builder.comment("Seconds for sprint pose to reach 98% of the target.")
                    .defineInRange("sprintBlendSeconds", 0.22, 0.05, 0.8);
            actionBlendSeconds = builder.comment("Crossfade at draw exit and reload boundaries. Zero disables.")
                    .defineInRange("actionBlendSeconds", 0.10, 0.0, 0.2);
            itemKick = builder.comment("Visual first-person item kick strength. Zero disables.")
                    .defineInRange("itemKick", 1.0, 0.0, 2.0);
            itemKickRiseSeconds = builder.comment("Seconds for the item to reach peak displacement.")
                    .defineInRange("itemKickRiseSeconds", 0.055, 0.015, 0.15);
            itemKickReturnSeconds = builder.comment("Seconds from peak item kick through the settling motion.")
                    .defineInRange("itemKickReturnSeconds", 0.24, 0.08, 0.6);
            kickRiseSeconds = builder.comment("Seconds for camera recoil to reach its peak.")
                    .defineInRange("kickRiseSeconds", 0.055, 0.015, 0.15);
            kickReturnSeconds = builder.comment("Seconds from peak camera kick to rest.")
                    .defineInRange("kickReturnSeconds", 0.60, 0.1, 1.2);
            builder.pop();

            builder.push("aiming");

            adsFovMultiplier = builder
                    .comment("FOV multiplier when aiming down sights.",
                            "Lower values = more zoom. (0.1 = 10% of normal FOV, 1.0 = no zoom)")
                    .defineInRange("adsFovMultiplier", 0.7, 0.1, 1.0);

            adsSensitivityMultiplier = builder
                    .comment("Mouse sensitivity multiplier when aiming down sights.",
                            "Lower values = slower mouse movement while ADS.")
                    .defineInRange("adsSensitivityMultiplier", 0.5, 0.1, 1.0);

            builder.pop();

            builder.push("visualEffects");
            photonEffects = builder.comment("Use Photon weapon effects. /weaponfx on and off save this setting.")
                    .define("photonEffects", true);
            particleQuality = builder.comment("AUTO follows Minecraft particles. REDUCED lowers budgets. MINIMAL disables particles and trails.")
                    .defineEnum("particleQuality", ParticleQuality.AUTO);
            exposureStrength = builder.comment("Screen brightening from local flashes. Zero keeps the flash sprite.")
                    .defineInRange("exposureStrength", 1.0, 0.0, 1.0);
            maxCartridges = builder.comment("Live cartridges per equipped weapon.")
                    .defineInRange("maxCartridges", 30, 0, 30);
            showTrails = builder.comment("Show projectile trails, including simple tracer particles.")
                    .define("showTrails", true);
            maxTrails = builder.comment("Maximum simultaneous Photon ribbons. Zero disables all trails.")
                    .defineInRange("maxTrails", 64, 0, 128);
            maxImpactEmitters = builder.comment("Concurrent block impact particle emitters.")
                    .defineInRange("maxImpactEmitters", 48, 0, 128);
            maxDecals = builder.defineInRange("maxDecals", 192, 0, 512);
            maxDecalsPerChunk = builder.defineInRange("maxDecalsPerChunk", 24, 0, 128);
            decalLifetimeScale = builder.comment("Scale mark lifetime and fade duration. Cooling stays in real ticks.")
                    .defineInRange("decalLifetimeScale", 1.0, 0.1, 4.0);
            impactGlowStrength = builder.comment("Opacity of the hot mask over the scorch.")
                    .defineInRange("impactGlowStrength", 1.0, 0.0, 1.0);
            builder.pop();

            builder.push("visual");

            showCrosshairWhileAds = builder
                    .comment("Whether to show the crosshair while aiming down sights.")
                    .define("showCrosshairWhileAds", false);

            showAmmoCounter = builder
                    .comment("Show ammo counter on the HUD.")
                    .define("showAmmoCounter", true);

            showFireModeIndicator = builder
                    .comment("Show current fire mode indicator on the HUD.")
                    .define("showFireModeIndicator", true);

            builder.pop();

            builder.push("audio");

            gunSoundVolume = builder
                    .comment("Volume multiplier for gun fire sounds.")
                    .defineInRange("gunSoundVolume", 1.0, 0.0, 2.0);

            reloadSoundVolume = builder
                    .comment("Volume multiplier for reload sounds.")
                    .defineInRange("reloadSoundVolume", 1.0, 0.0, 2.0);

            builder.pop();
        }
    }

    // ========== Server/Common Config ==========
    public static class Common {
        public final ModConfigSpec.BooleanValue allowGunDamage;
        public final ModConfigSpec.BooleanValue allowFriendlyFire;
        public final ModConfigSpec.DoubleValue globalDamageMultiplier;
        public final ModConfigSpec.IntValue maxAmmoStackSize;

        Common(ModConfigSpec.Builder builder) {
            builder.push("gameplay");

            allowGunDamage = builder
                    .comment("Whether guns can damage entities.",
                            "Set to false to disable all gun damage (useful for minigames).")
                    .define("allowGunDamage", true);

            allowFriendlyFire = builder
                    .comment("Whether guns can damage teammates/allies.")
                    .define("allowFriendlyFire", false);

            globalDamageMultiplier = builder
                    .comment("Global damage multiplier for all guns.",
                            "Use this to balance gun damage server-wide.")
                    .defineInRange("globalDamageMultiplier", 1.0, 0.0, 10.0);

            builder.pop();

            builder.push("items");

            maxAmmoStackSize = builder
                    .comment("Maximum stack size for ammo items.",
                            "Set to -1 to use default per-ammo-type limits.")
                    .defineInRange("maxAmmoStackSize", -1, -1, 999);

            builder.pop();
        }
    }

    // Static instances
    public static final ModConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    public static final ModConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    static {
        // Build client config
        ModConfigSpec.Builder clientBuilder = new ModConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();

        // Build common config
        ModConfigSpec.Builder commonBuilder = new ModConfigSpec.Builder();
        COMMON = new Common(commonBuilder);
        COMMON_SPEC = commonBuilder.build();
    }

    // Config reload handler
    @SubscribeEvent
    public static void onLoad(final ModConfigEvent event) {
        // Config values are automatically synced, no need for manual copying
        // But you can add validation or derived values here if needed
    }
}
