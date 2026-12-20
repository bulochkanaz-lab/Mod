package ua.vilnahramota.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;

/**
 * Клієнт → сервер: відповідь гравця у вікні розмови (TECH_SPEC 3.7): сесія, вузол, номер варіанта.
 * Сервер перевіряє, що сесія відкрита, вузол поточний, а варіант є й видимий; інакше пакет ігнорується з записом у лог.
 *
 * @param choice номер варіанта у вузлі (від 0) або NEXT для «далі» на репліці
 */
public record DialogueChoice(int session, String node, int choice) implements CustomPacketPayload {
    /** «Далі» на репліці без варіантів (пробіл, TECH_SPEC 7.7). */
    public static final int NEXT = -1;

    public static final Type<DialogueChoice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "dialogue_choice"));

    public static final StreamCodec<FriendlyByteBuf, DialogueChoice> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DialogueChoice::session,
            ByteBufCodecs.STRING_UTF8, DialogueChoice::node,
            ByteBufCodecs.VAR_INT, DialogueChoice::choice,
            DialogueChoice::new);

    @Override
    public Type<DialogueChoice> type() {
        return TYPE;
    }
}
