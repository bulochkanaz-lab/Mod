package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Сервер → клієнт: сюжету ще не видно, тож прибрати HUD і журнал. Надходить, коли історія повернулася
 * до виживання на галявині після того, як клієнт уже отримав знімок (наприклад, `/vg reset` посеред гри).
 */
public record StoryHidden() implements CustomPacketPayload {
    public static final Type<StoryHidden> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "story_hidden"));

    public static final StreamCodec<FriendlyByteBuf, StoryHidden> STREAM_CODEC = StreamCodec.unit(new StoryHidden());

    @Override
    public Type<StoryHidden> type() {
        return TYPE;
    }
}
