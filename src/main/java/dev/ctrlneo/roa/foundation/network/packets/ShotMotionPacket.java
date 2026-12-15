package dev.ctrlneo.roa.foundation.network.packets;

import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.client.GunAnimationStateManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** One owner notification for the detail clip and both procedural impulses. */
public record ShotMotionPacket(UUID stack, long sequence, float pitch, float yaw) implements CustomPacketPayload {
    public static final Type<ShotMotionPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roa.MODID, "shot_motion"));
    public static final StreamCodec<ByteBuf, ShotMotionPacket> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, ShotMotionPacket::stack,
            ByteBufCodecs.VAR_LONG, ShotMotionPacket::sequence,
            ByteBufCodecs.FLOAT, ShotMotionPacket::pitch,
            ByteBufCodecs.FLOAT, ShotMotionPacket::yaw,
            ShotMotionPacket::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> GunAnimationStateManager.acceptedShot(stack, sequence, pitch, yaw));
    }
}
