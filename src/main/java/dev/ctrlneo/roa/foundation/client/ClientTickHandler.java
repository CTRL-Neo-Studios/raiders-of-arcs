package dev.ctrlneo.roa.foundation.client;

import dev.ctrlneo.ctrlmotion.api.RigProfile.Transition;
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
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = "roa", value = Dist.CLIENT)
public class ClientTickHandler {

    @SubscribeEvent
    public static void onClientTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        Minecraft mc = Minecraft.getInstance();
        if (player != mc.player) return;

        var previous = GunAnimationStateManager.selected();
        boolean changed = GunAnimationStateManager.sync(player);
        if (changed && previous != null && previous.state().aiming)
            RoaPackets.sendToServer(new AimDownSightsPacket(InteractionHand.MAIN_HAND, false));
        var active = GunAnimationStateManager.selected();
        if (active == null) return;

        ItemStack mainHandStack = player.getMainHandItem();
        if (changed) triggerUnholster(mainHandStack, player);

        checkUnholsterCompletion(mainHandStack, player);
        handleKeybinds(player);
        var state = mainHandStack.get(RoaDataComponents.GUN_STATE.get());
        boolean reloading = state != null && state.isReloading();
        if (GunAnimationStateManager.isPlayerAiming() && (reloading ||
                (!RoaConfig.CLIENT.toggleAds.get() && !RoaKeybinds.AIM_DOWN_SIGHTS.isDown()))) {
            setAiming(false);
        }
        active.update(player.tickCount, (pose, elapsed) -> {
            var transitions = RoaRigProfiles.transitions(active.key().rig());
            var aim = transitions.getOrDefault("aim", Transition.INHERIT);
            var sprint = transitions.getOrDefault("sprint", Transition.INHERIT);
            var stats = GunUtils.getEffectiveStats(mainHandStack);
            boolean running = player.isSprinting() && player.onGround() && !pose.aiming && !reloading;
            pose.advance(elapsed, pose.aiming, running,
                    stats == null ? .2 : stats.adsSpeed(), aim,
                    RoaConfig.CLIENT.sprintBlendSeconds.get(), sprint, RoaConfig.CLIENT.aimBlendScale.get());
        });
        handleAutomaticFire(mc, mainHandStack);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        GunAnimationStateManager.clear();
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) GunAnimationStateManager.clear();
    }

    private static void setAiming(boolean aiming) {
        var pose = GunAnimationStateManager.current();
        if (pose == null || aiming == pose.aiming) return;
        pose.aiming = aiming;
        RoaPackets.sendToServer(new AimDownSightsPacket(InteractionHand.MAIN_HAND, aiming));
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
                    newAiming = !GunAnimationStateManager.isPlayerAiming();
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
