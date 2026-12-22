package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Сервер → клієнт: писар питає ім'я (TECH_SPEC 3.4, c1.auction). Клієнт показує поле вводу, відповідь — HeroName.
 */
public record NamePrompt() implements CustomPacketPayload {
    public static final Type<NamePrompt> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "name_prompt"));

    public static final StreamCodec<FriendlyByteBuf, NamePrompt> STREAM_CODEC = StreamCodec.unit(new NamePrompt());

    @Override
    public Type<NamePrompt> type() {
        return TYPE;
    }
}
