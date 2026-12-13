package dev.ctrlneo.roa.foundation.network.packets;

import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.network.RoaStreamCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Map;
import java.util.WeakHashMap;

public record AimDownSightsPacket(InteractionHand hand, boolean aiming) implements CustomPacketPayload {

    // Server thread only. Keep each player's animation pose for the lifetime of that player.
    private static final Map<Player, InteractionHand> AIMING_HANDS = new WeakHashMap<>();

    public static boolean isAiming(Player player, InteractionHand hand) {
        return AIMING_HANDS.get(player) == hand;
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
            if (aiming) {
                AIMING_HANDS.put(context.player(), hand);
            } else {
                AIMING_HANDS.remove(context.player(), hand);
            }
        });
    }
}
