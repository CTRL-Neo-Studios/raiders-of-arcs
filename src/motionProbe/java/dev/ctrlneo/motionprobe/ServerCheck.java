package dev.ctrlneo.motionprobe;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.JsonOps;
import dev.ctrlneo.ctrlmotion.api.SocketBinding;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.RoaItems;
import dev.ctrlneo.roa.foundation.data.codecs.RoaDataCodecs;
import dev.ctrlneo.roa.foundation.data.components.GunAttachmentsComponent;
import dev.ctrlneo.roa.foundation.data.components.GunReloadComponent;
import dev.ctrlneo.roa.foundation.data.components.GunStatsComponent;
import dev.ctrlneo.roa.foundation.data.structures.AttachmentSlot;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("motionprobe")
@PrefixGameTestTemplate(false)
public final class ServerCheck {
    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 3000)
    public static void verifyRegistrations(GameTestHelper helper) {
        for (String name : new String[]{"kettle", "rattler", "ferro"}) {
            var id = ResourceLocation.fromNamespaceAndPath("roa", name);
            helper.assertTrue(BuiltInRegistries.ITEM.containsKey(id), "Missing item " + id);
        }
        verifyOptic(helper);
        if (PeerRun.enabled()) {
            new PeerHost(helper).start();
        } else {
            verifyFerro(helper);
        }
    }

    private static void verifyFerro(GameTestHelper helper) {
        var level = helper.getLevel();
        var gun = RoaItems.FERRO.get();
        var state = RoaDataComponents.GUN_STATE.get();
        var magazine = RoaDataComponents.GUN_MAGAZINE.get();
        var stats = RoaDataComponents.GUN_STATS.get();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var stack = gun.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.getInventory().add(new ItemStack(RoaItems.HEAVY_AMMO.get(), 2));
        // An early press still cancels, and a customized 6 RPM stack stays customized.
        var custom = new GunStatsComponent(12, .98f, 1, 2, 6, 81, .85f, .3f, .2f, .8f);
        stack.set(stats, custom);
        gun.reload(player, stack);
        gun.tryFire(level, player, stack);
        helper.assertTrue(!stack.get(state).isReloading() && stack.get(magazine).isEmpty()
                && player.getInventory().countItem(RoaItems.HEAVY_AMMO.get()) == 2
                && custom.equals(stack.get(stats)), "Early trigger consumed ammo or changed custom stats");

        // Simulate an empty Ferro saved just after firing with the original 6 RPM defaults.
        stack.set(stats, new GunStatsComponent(9, .98f, 1, 2, 6, 81, .85f, .3f, .2f, .8f));
        stack.set(state, stack.get(state).fired(level.getGameTime()).resetBurst());
        gun.reload(player, stack);
        int ticks = GunReloadComponent.LEAD_IN_TICKS + stack.get(RoaDataComponents.GUN_RELOAD.get()).getReloadDurationTicks();
        helper.assertTrue(stack.get(state).isReloading(), "Ferro did not start loading heavy ammo");
        helper.runAfterDelay(ticks, () -> {
            gun.inventoryTick(stack, level, player, 0, true);
            helper.assertTrue(stack.get(magazine).currentAmmo() == 1, "Ferro did not chamber one round");
            gun.tryFire(level, player, stack);
            helper.assertTrue(stack.get(state).lastFireTime() == level.getGameTime()
                    && stack.get(magazine).isEmpty(), "Saved Ferro rejected the first shot after reload");
            helper.assertTrue(stack.get(stats).equals(gun.getDefaultStats()), "Stale Ferro stats");
            gun.reload(player, stack);
            helper.runAfterDelay(ticks, () -> {
                // Same deadline, but process the trigger packet before the inventory tick.
                gun.tryFire(level, player, stack);
                gun.inventoryTick(stack, level, player, 0, true);
                helper.assertTrue(stack.get(state).lastFireTime() == level.getGameTime()
                        && !stack.get(state).isReloading() && stack.get(magazine).isEmpty()
                        && player.getInventory().countItem(RoaItems.HEAVY_AMMO.get()) == 0,
                        "Ferro missed a completion-tick shot or duplicated ammo");
                MotionProbe.passed();
                helper.succeed();
            });
        });
    }

    // A vanilla stack stands in for a future optic. No fixture item ships in RoA.
    static final SocketBinding OPTIC = new SocketBinding("roa_aim", SocketBinding.FORWARD, SocketBinding.UP,
            new Vec3(.5, 1, 2));

    static GunAttachmentsComponent attachments() {
        var optic = new ItemStack(Items.SPYGLASS);
        optic.set(RoaDataComponents.AIM_SOCKET.get(), OPTIC);
        return GunAttachmentsComponent.EMPTY.withAttachment(AttachmentSlot.OPTIC, optic);
    }

    private static void verifyOptic(GameTestHelper helper) {
        // Parse the development example without issuing a command or modifying a player.
        try {
            var argument = new StringReader("""
                    roa:kettle[roa:gun_attachments={muzzle:{},underbarrel:{},magazine:{},stock:{},optic:{id:"minecraft:spyglass",count:1,components:{"roa:aim_socket":{bone:"roa_aim",eye_offset:[0.0d,1.0d,0.0d]}}}}]""");
            var parsed = new ItemParser(helper.getLevel().registryAccess()).parse(argument);
            var parts = parsed.components().get(RoaDataComponents.GUN_ATTACHMENTS.get()).orElseThrow();
            var socket = parts.optic().get(RoaDataComponents.AIM_SOCKET.get());
            helper.assertTrue(!argument.canRead() && socket != null && socket.eyeOffset().equals(SocketBinding.UP),
                    "Invalid socket example");
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("Cannot parse the socket example", e);
        }
        var ops = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var codec = RoaDataCodecs.GUN_ATTACHMENTS_COMPONENT_CODEC;
        var data = codec.encodeStart(ops, attachments()).getOrThrow().getAsJsonObject();
        var restored = codec.parse(ops, data).getOrThrow();
        helper.assertTrue(restored.getAttachmentCount() == 1 && restored.hasAnyAttachments()
                && OPTIC.equals(restored.getAttachment(AttachmentSlot.OPTIC).get(RoaDataComponents.AIM_SOCKET.get())),
                "Optic save round trip failed");
        data.remove("optic");
        helper.assertTrue(codec.parse(ops, data).getOrThrow().optic().isEmpty(), "Legacy attachment data failed");
        var withStock = restored.withAttachment(AttachmentSlot.STOCK, new ItemStack(Items.STICK));
        helper.assertTrue(withStock.optic().is(Items.SPYGLASS)
                && withStock.withoutAttachment(AttachmentSlot.OPTIC).stock().is(Items.STICK)
                && !restored.withoutAttachment(AttachmentSlot.OPTIC).hasAnyAttachments(), "Slot cross-talk");
        var malformed = RoaDataCodecs.AIM_SOCKET.encodeStart(ops, OPTIC).getOrThrow().getAsJsonObject();
        malformed.add("up", Vec3.CODEC.encodeStart(ops, SocketBinding.FORWARD).getOrThrow());
        helper.assertTrue(RoaDataCodecs.AIM_SOCKET.parse(ops, malformed).error().isPresent(), "Parallel axes accepted");
    }
}
