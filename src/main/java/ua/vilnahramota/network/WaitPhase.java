package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Клієнт → сервер: «Зачекати» (TECH_SPEC 3.5, 3.7). Ранок стає вечором, вечір — ніччю. Ніч закінчує лише сон.
 * Сервер перевіряє, чи зараз сюжетний час і чи не йде сцена чи розмова.
 */
public record WaitPhase() implements CustomPacketPayload {
    public static final Type<WaitPhase> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "wait_phase"));

    public static final StreamCodec<FriendlyByteBuf, WaitPhase> STREAM_CODEC = StreamCodec.unit(new WaitPhase());

    @Override
    public Type<WaitPhase> type() {
        return TYPE;
    }
}
