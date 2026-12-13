package dev.ctrlneo.roa.foundation.network.packets;

import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.RoaDataComponents;
import dev.ctrlneo.roa.foundation.items.GunItem;
import dev.ctrlneo.roa.foundation.network.RoaStreamCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record AimDownSightsPacket(InteractionHand hand, boolean aiming) implements CustomPacketPayload {

    public static boolean isAiming(Player player, InteractionHand hand) {
        return player.getItemInHand(hand).has(RoaDataComponents.AIMING.get());
    }

    public static final CustomPacketPayload.Type<AimDownSightsPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Roa.MODID, "aim_down_sights"));

    public static final StreamCodec<ByteBuf, AimDownSightsPacket> STREAM_CODEC = StreamCodec.composite(
            RoaStreamCodecs.INTERACTION_HAND,
            AimDownSightsPacket::hand,
            ByteBufCodecs.BOOL,
            AimDownSightsPacket::aiming,
            AimDownSightsPacket::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            var stack = context.player().getItemInHand(hand);
            if (!(stack.getItem() instanceof GunItem)) return;
            var state = stack.get(RoaDataComponents.GUN_STATE.get());
            if (aiming && state != null && !state.isReloading()) {
                stack.set(RoaDataComponents.AIMING.get(), true);
            } else {
                stack.remove(RoaDataComponents.AIMING.get());
            }
        });
    }
}
