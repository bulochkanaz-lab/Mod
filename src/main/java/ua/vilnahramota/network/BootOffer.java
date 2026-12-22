package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Сервер → клієнт: герой здався, і по дорозі до міста може сховати в чоботі один предмет (сценарій, розділ 1).
 * Клієнт показує свій інвентар, відповідь — BootChoice. Решту речей заберуть.
 */
public record BootOffer() implements CustomPacketPayload {
    public static final Type<BootOffer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "boot_offer"));

    public static final StreamCodec<FriendlyByteBuf, BootOffer> STREAM_CODEC = StreamCodec.unit(new BootOffer());

    @Override
    public Type<BootOffer> type() {
        return TYPE;
    }
}
