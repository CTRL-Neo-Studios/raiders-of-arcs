package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.roa.RoaConfig;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.RoaKeybinds;
import dev.ctrlneo.roa.foundation.RoaPackets;
import dev.ctrlneo.roa.foundation.data.components.*;
import dev.ctrlneo.roa.foundation.data.structures.GunFireMode;
import dev.ctrlneo.roa.foundation.items.GunItem;
import dev.ctrlneo.roa.foundation.network.packets.AimDownSightsPacket;
import dev.ctrlneo.roa.foundation.network.packets.CycleFireModePacket;
import dev.ctrlneo.roa.foundation.network.packets.FireGunPacket;
import dev.ctrlneo.roa.foundation.network.packets.OpenAttachmentsScreenPacket;
import dev.ctrlneo.roa.foundation.network.packets.ReloadGunPacket;
import dev.ctrlneo.roa.foundation.utils.GunUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = "roa", value = Dist.CLIENT)
public class ClientTickHandler {

    @SubscribeEvent
    public static void onClientTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer)) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;

        if (player == null) {
            return;
        }

        ItemStack mainHandStack = player.getMainHandItem();
        if (!(mainHandStack.getItem() instanceof GunItem gunItem)) {
            resetHeldItem();
            return;
        }

        int slot = player.getInventory().selected;
        if (player != previousPlayer || slot != previousSlot || previousGun != gunItem) {
            resetHeldItem();
            previousPlayer = player;
            previousSlot = slot;
            previousGun = gunItem;
            GunAnimationStateManager.draw(player.level().getGameTime());
            triggerUnholster(mainHandStack, player);
        }

        // Update ADS transition speed
        GunStatsComponent stats = GunUtils.getEffectiveStats(mainHandStack);
        if (stats != null) {
            AdsStateManager.setTransitionSpeed(stats.adsSpeed() * RoaConfig.CLIENT.aimBlendScale.get().floatValue());
        }

        checkUnholsterCompletion(mainHandStack, player);
        handleKeybinds(player);
        var state = mainHandStack.get(RoaDataComponents.GUN_STATE.get());
        boolean reloading = state != null && state.isReloading();
        if (AdsStateManager.isPlayerAiming() && (reloading ||
                (!RoaConfig.CLIENT.toggleAds.get() && !RoaKeybinds.AIM_DOWN_SIGHTS.isDown()))) {
            setAiming(false);
        }
        AdsStateManager.updateAdsProgress();
        GunAnimationStateManager.tick(player.isSprinting() && player.onGround()
                && !AdsStateManager.isPlayerAiming() && !reloading, RoaConfig.CLIENT.sprintBlendSeconds.get());
        handleAutomaticFire(mc, mainHandStack);
    }

    private static LocalPlayer previousPlayer;
    private static GunItem previousGun;
    private static int previousSlot;

    private static void setAiming(boolean aiming) {
        if (aiming == AdsStateManager.isPlayerAiming()) return;
        AdsStateManager.setAiming(aiming);
        RoaPackets.sendToServer(new AimDownSightsPacket(InteractionHand.MAIN_HAND, aiming));
    }

    private static void resetHeldItem() {
        if (previousGun == null) return;
        setAiming(false);
        AdsStateManager.reset();
        RecoilManager.releaseItem();
        GunAnimationStateManager.reset();
        previousGun = null;
        previousPlayer = null;
    }

    private static void triggerUnholster(ItemStack gunStack, LocalPlayer player) {
        GunStateComponent state = gunStack.get(RoaDataComponents.GUN_STATE.get());
        if (state == null) return;
        
        // Start unholster
        long currentTime = player.level().getGameTime();
        gunStack.set(RoaDataComponents.GUN_STATE.get(), state.withUnholstering(true, currentTime));
        
        // Play unholster sound (optional)
        player.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.8f, 1.0f);
    }
    
    private static void checkUnholsterCompletion(ItemStack gunStack, LocalPlayer player) {
        GunStateComponent state = gunStack.get(RoaDataComponents.GUN_STATE.get());
        if (state == null || !state.isUnholstering()) {
            return;
        }
        
        GunStatsComponent stats = GunUtils.getEffectiveStats(gunStack);
        long currentTime = player.level().getGameTime();
        
        // Check if unholster is complete
        if (state.isUnholsterComplete(currentTime, stats.getUnholsterTicks())) {
            // Complete unholster
            gunStack.set(RoaDataComponents.GUN_STATE.get(), state.completeUnholster());
            
            // Play ready sound (optional)
            player.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.6f, 1.2f);
        }
    }

    private static void handleAutomaticFire(Minecraft mc, ItemStack gunStack) {
        // Check if attack key is being held (use vanilla attack key for shooting)
        // This allows compatibility with vanilla controls
        if (!mc.options.keyAttack.isDown()) {
            return;
        }

        // Check if gun is in automatic fire mode
        GunFireModesComponent modes = gunStack.get(RoaDataComponents.GUN_FIRE_MODES.get());
        if (modes == null || modes.currentMode() != GunFireMode.AUTOMATIC_FIRE) {
            return;
        }

        // Don't fire if a screen is open
        if (mc.screen != null) {
            return;
        }

        RoaPackets.sendToServer(new FireGunPacket(InteractionHand.MAIN_HAND, true));
    }

    private static void handleKeybinds(LocalPlayer player) {
        ItemStack mainHandStack = player.getMainHandItem();
        
        // ADS (Right Mouse Button by default, but rebindable!)
        while (RoaKeybinds.AIM_DOWN_SIGHTS.consumeClick()) {
            if (mainHandStack.getItem() instanceof GunItem) {
                // Check if currently reloading - can't aim while reloading
                GunStateComponent gunState = mainHandStack.get(RoaDataComponents.GUN_STATE.get());
                if (gunState != null && gunState.isReloading()) {
                    continue;
                }
                
                boolean toggleAds = RoaConfig.CLIENT.toggleAds.get();
                boolean newAiming;

                if (toggleAds) {
                    // Toggle mode - flip the state
                    newAiming = !AdsStateManager.isPlayerAiming();
                } else {
                    // Hold mode - always set to true on press
                    newAiming = true;
                }

                setAiming(newAiming);

                // Cancel sprint when starting to aim
                if (newAiming && player.isSprinting()) {
                    player.setSprinting(false);
                }
            }
        }
        
        // Reload (R)
        while (RoaKeybinds.RELOAD.consumeClick()) {
            RoaPackets.sendToServer(new ReloadGunPacket(InteractionHand.MAIN_HAND));
        }

        // Fire Mode Cycle (B)
        while (RoaKeybinds.FIRE_MODE_CYCLE.consumeClick()) {
            RoaPackets.sendToServer(new CycleFireModePacket(InteractionHand.MAIN_HAND));
        }

        // Open Attachments UI (I)
        while (RoaKeybinds.OPEN_ATTACHMENTS.consumeClick()) {
            RoaPackets.sendToServer(new OpenAttachmentsScreenPacket(InteractionHand.MAIN_HAND));
        }
    }
}
