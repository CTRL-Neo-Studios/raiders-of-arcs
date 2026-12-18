package dev.ctrlneo.roa.photon;

import dev.ctrlneo.roa.Roa;
import dev.ctrlneo.roa.foundation.RoaPackets;
import dev.ctrlneo.roa.foundation.entity.BulletEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Negotiate the cosmetic impact channel separately from gameplay. Keep server dispatch independent of rendering. */
@EventBusSubscriber(modid = Roa.MODID)
public record ImpactPacket(int source, ResourceLocation item, int state, BlockHitResult hit) implements CustomPacketPayload {
    static final Type<ImpactPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roa.MODID, "block_impact"));
    private static final StreamCodec<FriendlyByteBuf, ImpactPacket> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeVarInt(p.source);
        buf.writeResourceLocation(p.item);
        buf.writeVarInt(p.state);
        buf.writeBlockHitResult(p.hit);
    }, buf -> new ImpactPacket(buf.readVarInt(), buf.readResourceLocation(), buf.readVarInt(), buf.readBlockHitResult()));

    @Override public Type<ImpactPacket> type() { return TYPE; }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(Roa.MODID).versioned("1").optional().playToClient(TYPE, CODEC,
                (packet, ctx) -> ctx.enqueueWork(() -> ImpactEffects.receive(packet)));
        BulletEntity.setBlockImpactEffect(ImpactPacket::send);
    }

    private static void send(BulletEntity projectile, BlockHitResult hit) {
        var item = projectile.tracerItem();
        if (item == null || !(projectile.level() instanceof ServerLevel level)) return;
        var packet = new ImpactPacket(projectile.getId(), item, Block.getId(level.getBlockState(hit.getBlockPos())), hit);
        for (var player : level.players()) {
            if (player.distanceToSqr(hit.getLocation()) <= 48 * 48 && NetworkRegistry.hasChannel(player.connection, TYPE.id()))
                RoaPackets.sendToPlayer(player, packet);
        }
    }
}
