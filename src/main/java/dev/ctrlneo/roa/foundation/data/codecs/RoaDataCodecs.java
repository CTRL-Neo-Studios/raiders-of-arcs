package dev.ctrlneo.roa.foundation.data.codecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.ctrlneo.ctrlmotion.api.SocketBinding;
import dev.ctrlneo.roa.foundation.data.components.*;
import dev.ctrlneo.roa.foundation.data.structures.GunFireMode;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public class RoaDataCodecs {
    public static final Codec<GunFireModesComponent> GUN_FIRE_MODES_COMPONENT_CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    GunFireMode.CODEC
                            .fieldOf("current_mode")
                            .forGetter(GunFireModesComponent::currentMode),
                    GunFireMode.CODEC.listOf()
                            .fieldOf("available_modes")
                            .forGetter(GunFireModesComponent::availableModes)
            ).apply(instance, GunFireModesComponent::new));

    public static final StreamCodec<ByteBuf, GunFireModesComponent> STREAM_GUN_FIRE_MODES_COMPONENT_CODEC =
            StreamCodec.composite(
                    GunFireMode.STREAM_CODEC,
                    GunFireModesComponent::currentMode,
                    GunFireMode.STREAM_CODEC.apply(ByteBufCodecs.list()),
                    GunFireModesComponent::availableModes,
                    GunFireModesComponent::new
            );

    public static final Codec<GunMagazineComponent> GUN_MAGAZINE_COMPONENT_CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    Codec.INT.fieldOf("current_ammo").forGetter(GunMagazineComponent::currentAmmo),
                    Codec.INT.fieldOf("base_capacity").forGetter(GunMagazineComponent::baseCapacity),
                    BuiltInRegistries.ITEM.holderByNameCodec().fieldOf("ammo_type").forGetter(GunMagazineComponent::ammoType)
            ).apply(instance, GunMagazineComponent::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, GunMagazineComponent> STREAM_GUN_MAGAZINE_COMPONENT_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT,
                    GunMagazineComponent::currentAmmo,
                    ByteBufCodecs.VAR_INT,
                    GunMagazineComponent::baseCapacity,
                    ByteBufCodecs.holderRegistry(Registries.ITEM),
                    GunMagazineComponent::ammoType,
                    GunMagazineComponent::new
            );

    public static final Codec<GunStatsComponent> GUN_STATS_COMPONENT_CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    Codec.FLOAT.fieldOf("damage").forGetter(GunStatsComponent::damage),
                    Codec.FLOAT.fieldOf("accuracy").forGetter(GunStatsComponent::accuracy),
                    Codec.FLOAT.fieldOf("recoil_vertical").forGetter(GunStatsComponent::recoilVertical),
                    Codec.FLOAT.fieldOf("recoil_horizontal").forGetter(GunStatsComponent::recoilHorizontal),
                    Codec.INT.fieldOf("fire_rate").forGetter(GunStatsComponent::fireRate),
                    Codec.FLOAT.fieldOf("range").forGetter(GunStatsComponent::range),
                    Codec.FLOAT.fieldOf("armor_penetration").forGetter(GunStatsComponent::armorPenetration),
                    Codec.FLOAT.fieldOf("ads_speed").forGetter(GunStatsComponent::adsSpeed),
                    Codec.FLOAT.fieldOf("unholster_speed").forGetter(GunStatsComponent::unholsterSpeed),
                    Codec.FLOAT.fieldOf("fov_zoom_multiplier").forGetter(GunStatsComponent::fovZoomMultiplier)
            ).apply(instance, GunStatsComponent::new));

    public static final StreamCodec<ByteBuf, GunStatsComponent> STREAM_GUN_STATS_COMPONENT_CODEC =
            new StreamCodec<>() {
                @Override
                public GunStatsComponent decode(ByteBuf buffer) {
                    return new GunStatsComponent(
                            buffer.readFloat(),  // damage
                            buffer.readFloat(),  // accuracy
                            buffer.readFloat(),  // recoilVertical
                            buffer.readFloat(),  // recoilHorizontal
                            buffer.readInt(),    // fireRate
                            buffer.readFloat(),  // range
                            buffer.readFloat(),  // armorPenetration
                            buffer.readFloat(),  // adsSpeed
                            buffer.readFloat(),  // unholsterSpeed
                            buffer.readFloat()   // fov_zoom_multiplier
                    );
                }

                @Override
                public void encode(ByteBuf buffer, GunStatsComponent value) {
                    buffer.writeFloat(value.damage());
                    buffer.writeFloat(value.accuracy());
                    buffer.writeFloat(value.recoilVertical());
                    buffer.writeFloat(value.recoilHorizontal());
                    buffer.writeInt(value.fireRate());
                    buffer.writeFloat(value.range());
                    buffer.writeFloat(value.armorPenetration());
                    buffer.writeFloat(value.adsSpeed());
                    buffer.writeFloat(value.unholsterSpeed());
                    buffer.writeFloat(value.fovZoomMultiplier());
                }
            };


    public static final Codec<GunStateComponent> GUN_STATE_COMPONENT_CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    Codec.BOOL.fieldOf("is_reloading").forGetter(GunStateComponent::isReloading),
                    Codec.LONG.fieldOf("reload_start_time").forGetter(GunStateComponent::reloadStartTime),
                    Codec.INT.fieldOf("current_sequence_rounds").forGetter(GunStateComponent::currentSequenceRounds),
                    Codec.BOOL.fieldOf("is_unholstering").forGetter(GunStateComponent::isUnholstering),
                    Codec.LONG.fieldOf("unholster_start_time").forGetter(GunStateComponent::unholsterStartTime),
                    Codec.LONG.fieldOf("last_fire_time").forGetter(GunStateComponent::lastFireTime),
                    Codec.INT.fieldOf("burst_shots_fired").forGetter(GunStateComponent::burstShotsFired)
            ).apply(instance, GunStateComponent::new));

    public static final StreamCodec<ByteBuf, GunStateComponent> STREAM_GUN_STATE_COMPONENT_CODEC =
            new StreamCodec<>() {
                @Override
                public GunStateComponent decode(ByteBuf buffer) {
                    return new GunStateComponent(
                            buffer.readBoolean(),  // isReloading
                            buffer.readLong(),     // reloadStartTime
                            buffer.readInt(),      // currentSequenceRounds
                            buffer.readBoolean(),  // isUnholstering
                            buffer.readLong(),     // unholsterStartTime
                            buffer.readLong(),     // lastFireTime
                            buffer.readInt()       // burstShotsFired
                    );
                }

                @Override
                public void encode(ByteBuf buffer, GunStateComponent value) {
                    buffer.writeBoolean(value.isReloading());
                    buffer.writeLong(value.reloadStartTime());
                    buffer.writeInt(value.currentSequenceRounds());
                    buffer.writeBoolean(value.isUnholstering());
                    buffer.writeLong(value.unholsterStartTime());
                    buffer.writeLong(value.lastFireTime());
                    buffer.writeInt(value.burstShotsFired());
                }
            };
    
    public static final Codec<GunReloadComponent> GUN_RELOAD_COMPONENT_CODEC =
            GunReloadComponent.CODEC;

    public static final StreamCodec<ByteBuf, GunReloadComponent> STREAM_GUN_RELOAD_COMPONENT_CODEC =
            GunReloadComponent.STREAM_CODEC;

    public static final Codec<AttachmentModifiersComponent> ATTACHMENT_MODIFIERS_COMPONENT_CODEC =
            AttachmentModifiersComponent.CODEC;

    public static final StreamCodec<ByteBuf, AttachmentModifiersComponent> STREAM_ATTACHMENT_MODIFIERS_COMPONENT_CODEC =
            AttachmentModifiersComponent.STREAM_CODEC;

    public static final Codec<SocketBinding> AIM_SOCKET = RecordCodecBuilder.<SocketBinding>create(instance ->
            instance.group(
                    Codec.STRING.fieldOf("bone").forGetter(SocketBinding::bone),
                    Vec3.CODEC.optionalFieldOf("forward", SocketBinding.FORWARD).forGetter(SocketBinding::forward),
                    Vec3.CODEC.optionalFieldOf("up", SocketBinding.UP).forGetter(SocketBinding::up),
                    Vec3.CODEC.optionalFieldOf("eye_offset", Vec3.ZERO).forGetter(SocketBinding::eyeOffset)
            ).apply(instance, SocketBinding::new)).validate(binding -> binding.isValid()
                    ? DataResult.success(binding)
                    : DataResult.error(() -> "Expected a named socket, finite offset and independent forward/up axes"));

    public static final Codec<GunAttachmentsComponent> GUN_ATTACHMENTS_COMPONENT_CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    ItemStack.OPTIONAL_CODEC.fieldOf("muzzle").forGetter(GunAttachmentsComponent::muzzle),
                    ItemStack.OPTIONAL_CODEC.fieldOf("underbarrel").forGetter(GunAttachmentsComponent::underbarrel),
                    ItemStack.OPTIONAL_CODEC.fieldOf("magazine").forGetter(GunAttachmentsComponent::magazine),
                    ItemStack.OPTIONAL_CODEC.fieldOf("stock").forGetter(GunAttachmentsComponent::stock),
                    ItemStack.OPTIONAL_CODEC.optionalFieldOf("optic", ItemStack.EMPTY).forGetter(GunAttachmentsComponent::optic)
            ).apply(instance, GunAttachmentsComponent::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, GunAttachmentsComponent> STREAM_GUN_ATTACHMENTS_COMPONENT_CODEC =
            StreamCodec.composite(
                    ItemStack.OPTIONAL_STREAM_CODEC, GunAttachmentsComponent::muzzle,
                    ItemStack.OPTIONAL_STREAM_CODEC, GunAttachmentsComponent::underbarrel,
                    ItemStack.OPTIONAL_STREAM_CODEC, GunAttachmentsComponent::magazine,
                    ItemStack.OPTIONAL_STREAM_CODEC, GunAttachmentsComponent::stock,
                    ItemStack.OPTIONAL_STREAM_CODEC, GunAttachmentsComponent::optic,
                    GunAttachmentsComponent::new
            );

    public static void register() {

    }
}