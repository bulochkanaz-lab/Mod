package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Сервер → клієнт: що змінилося й через що (TECH_SPEC 3.7). HUD показує це 3 секунди: стрілка, назва шкали,
 * причина (7.2, «▲ Довіра Злати · Полагодили дах»). Числа видно в журналі.
 *
 * @param scale  ідентифікатор шкали: trust_zlata, respect_city, patience_hanna, anger_baron
 * @param delta  на скільки змінилася шкала; знак дає стрілку
 * @param reason ключ причини (назва завдання) або порожньо
 */
public record ToastCue(String scale, int delta, String reason) implements CustomPacketPayload {
    public static final Type<ToastCue> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "toast_cue"));

    public static final StreamCodec<FriendlyByteBuf, ToastCue> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ToastCue::scale,
            ByteBufCodecs.VAR_INT, ToastCue::delta,
            ByteBufCodecs.STRING_UTF8, ToastCue::reason,
            ToastCue::new);

    @Override
    public Type<ToastCue> type() {
        return TYPE;
    }
}
