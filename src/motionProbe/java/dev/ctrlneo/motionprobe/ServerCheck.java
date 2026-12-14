package dev.ctrlneo.motionprobe;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.JsonOps;
import dev.ctrlneo.ctrlmotion.api.SocketBinding;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.data.codecs.RoaDataCodecs;
import dev.ctrlneo.roa.foundation.data.components.GunAttachmentsComponent;
import dev.ctrlneo.roa.foundation.data.structures.AttachmentSlot;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("motionprobe")
@PrefixGameTestTemplate(false)
public final class ServerCheck {
    @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty", timeoutTicks = 3000)
    public static void verifyRegistrations(GameTestHelper helper) {
        for (String name : new String[]{"kettle", "rattler"}) {
            var id = ResourceLocation.fromNamespaceAndPath("roa", name);
            helper.assertTrue(BuiltInRegistries.ITEM.containsKey(id), "Missing item " + id);
        }
        verifyOptic(helper);
        if (PeerRun.enabled()) {
            new PeerHost(helper).start();
        } else {
            MotionProbe.passed();
            helper.succeed();
        }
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
