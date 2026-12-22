package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Клієнт → сервер: що сховати в чоботі (сценарій, розділ 1). Сервер перевіряє, чи герой справді здався
 * й чи речі ще не забрали, і бере зі слота не більше дозволеного.
 *
 * @param slot слот інвентарю гравця або -1, якщо нічого не ховати
 */
public record BootChoice(int slot) implements CustomPacketPayload {
    public static final Type<BootChoice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "boot_choice"));

    public static final StreamCodec<FriendlyByteBuf, BootChoice> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BootChoice::slot,
            BootChoice::new);

    @Override
    public Type<BootChoice> type() {
        return TYPE;
    }
}
