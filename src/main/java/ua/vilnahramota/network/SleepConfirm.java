package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Клієнт → сервер: гравець прочитав прогноз і лягає спати (TECH_SPEC 3.5). Сервер перевіряє ліжко
 * й рахує прогноз наново: якщо в ньому є небезпечний рядок, сон можливий лише з acceptDanger.
 *
 * @param acceptDanger гравець підтвердив небезпечні рядки прогнозу
 */
public record SleepConfirm(boolean acceptDanger) implements CustomPacketPayload {
    public static final Type<SleepConfirm> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "sleep_confirm"));

    public static final StreamCodec<FriendlyByteBuf, SleepConfirm> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SleepConfirm::acceptDanger,
            SleepConfirm::new);

    @Override
    public Type<SleepConfirm> type() {
        return TYPE;
    }
}
